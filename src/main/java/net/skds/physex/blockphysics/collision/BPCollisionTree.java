package net.skds.physex.blockphysics.collision;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectHeapPriorityQueue;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.skds.lib2.mat.FastMath;
import net.skds.lib2.shapes.FastAABBTree;
import net.skds.physex.blockphysics.BlockPhysicsUtils;
import net.skds.physex.blockphysics.entity.BPFallingBlock;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Objects;
import java.util.function.ObjIntConsumer;

public final class BPCollisionTree {

	private static final int INITIAL_SIZE = 64;
	private static final Comparator<BPCollisionPair> COMP = (a, b) -> Double.compare(a.priority(), b.priority());

	private final ObjIntConsumer<BPCollisionNode> collider = this::checkCollision;
	private final ObjIntConsumer<BPCollisionNode> enqueueInvalidator = (n, i) -> enqueue(n);
	private final ObjIntConsumer<BPCollisionPair> invalidator = this::invalidateCollision;

	public final FastAABBTree<BPCollisionNode> tree = new FastAABBTree<>(INITIAL_SIZE);
	private final IntOpenHashSet dirtySet = new IntOpenHashSet(INITIAL_SIZE);
	private final ArrayDeque<BPCollisionNode> dirtyQueue = new ArrayDeque<>(INITIAL_SIZE);
	private final FastAABBTree<BPCollisionPair> collisionTree = new FastAABBTree<>(INITIAL_SIZE * 2);
	private final IntArrayList collisionsToRemove = new IntArrayList(INITIAL_SIZE);
	private final ObjectHeapPriorityQueue<BPCollisionPair> collisions = new ObjectHeapPriorityQueue<>(INITIAL_SIZE, COMP);

	private BPCollisionNode currentNode = null;

	public void enqueue(BPCollisionNode node) {
		if (dirtySet.add(node.getIndex())) {
			dirtyQueue.addLast(node);
			node.setDirty(true);
		}
	}

	public void remove(BPCollisionNode node) {
		dirtySet.remove(node.getIndex());
		tree.remove(node.getIndex());
	}

	private void checkCollision(BPCollisionNode n2, int index) {
		BPCollisionNode n1 = this.currentNode;
		int targIndex = n1.getIndex();
		if (n2.isDirty()) {
			if (n1 == n2) return;
		} else if (targIndex >= index) return;
		BPFallingBlock b1 = n1.fallingBlock;
		BPFallingBlock b2 = n2.fallingBlock;

		Vec3 t1 = n1.getLimitedTravel();
		Vec3 t2 = n2.getLimitedTravel();
		double dtx = t2.x - t1.x;
		double dty = t2.y - t1.y;
		double dtz = t2.z - t1.z;
		var cr = BlockPhysicsUtils.sweptAABB(b2.getBoundingBox(), b1.getBoundingBox(), dtx, dty, dtz);
		if (cr != null) {
			if (cr.depth() == 0) {
				Vec3 v1 = b1.getDeltaMovement();
				Vec3 v2 = b2.getDeltaMovement();
				double dvx = v2.x - v1.x;
				double dvy = v2.y - v1.y;
				double dvz = v2.z - v1.z;
				if (Math.abs(dvx) < 1E-7 && Math.abs(dvy) < 1E-7 && Math.abs(dvz) < 1E-7) return;
				if (net.skds.lib2.mat.vec3.Vec3.dot(
						dvx, dvy, dvz,
						b1.getX() - b2.getX(),
						b1.getY() - b2.getY(),
						b1.getZ() - b2.getZ()
				) <= 0) return;
			}

			BPCollisionPair cp = new BPCollisionPair(n1, n2, cr);
			collisions.enqueue(cp);
			var box1 = b1.getBroadAABB();
			var box2 = b2.getBroadAABB();
			collisionTree.put(box1.minX, box1.minY, box1.minZ, box1.maxX, box1.maxY, box1.maxZ, cp);
			collisionTree.put(box2.minX, box2.minY, box2.minZ, box2.maxX, box2.maxY, box2.maxZ, cp);
		}
	}

	private void resolveCollision(BPCollisionPair cp) {
		if (!cp.isValid()) return;
		BPCollisionNode n1 = cp.block1;
		BPCollisionNode n2 = cp.block2;
		BPFallingBlock fb1 = n1.fallingBlock;
		BPFallingBlock fb2 = n2.fallingBlock;
		AABB box1 = fb1.getBroadAABB();
		AABB box2 = fb2.getBroadAABB();
		BlockPhysicsUtils.CollisionResult cr = cp.collision;

		double t = cr.tHit();
		Direction normal = Objects.requireNonNullElse(cr.normal(), Direction.UP);

		Vec3 v = fb1.getDeltaMovement().subtract(fb2.getDeltaMovement());
		double mov1 = n1.getEffectiveMovability(v.reverse());
		double mov2 = n2.getEffectiveMovability(v);
		double moveSum = mov1 + mov2;
		if (moveSum < 1E-7) {
			return;
		}
		boolean stuck = t == 0 && cr.depth() > 0;
		if (stuck) {
			fb1.doMove(normal.getUnitVec3().scale(-cr.depth() * mov1 / moveSum));
			fb2.doMove(normal.getUnitVec3().scale(cr.depth() * mov2 / moveSum));
			//return;
		}
		double em = 1 / moveSum;
		Vec3 nVec = normal.getUnitVec3();
		double vNorm = nVec.dot(v);
		double vBounce = vNorm * (getBounce((float) vNorm, fb1, fb2) + 1);
		double iNorm = vBounce * em;
		Vec3 tan = v.subtract(nVec.scale(vNorm));
		double vTan = tan.length();
		Vec3 iTotal;
		if (vTan < 1E-7) {
			iTotal = nVec.scale(iNorm);
		} else {
			double iTan = vTan * em;
			double frictionThreshold = getFriction(fb1, fb2) * iNorm;
			iTan = FastMath.clamp(-iTan, -frictionThreshold, frictionThreshold);
			iTotal = tan.scale(iTan / vTan).add(nVec.scale(iNorm));
		}
		t *= (1 - 1E-7);
		//if (stuck) {
		//	System.out.println("==================== " + cr.depth());
		//	System.out.println(iTotal);
		//	System.out.println(fb1.getDeltaMovement());
		//	System.out.println(fb2.getDeltaMovement());
		//}

		n1.addTravel(t);
		n2.addTravel(t);
		n1.setBlockCollision(null);
		n2.setBlockCollision(null);

		if (!stuck) {
			fb1.doMove(n1.getLimitedTravel().scale(t));
			fb2.doMove(n2.getLimitedTravel().scale(t));
		}

		fb1.applyImpulse(iTotal.reverse());
		fb2.applyImpulse(iTotal);

		fb1.updateTravelLimit();
		fb2.updateTravelLimit();

		invalidateCollisions(box1, box2, fb1.getBroadAABB(), fb2.getBroadAABB());
	}

	private static float getBounce(float vNorm, BPFallingBlock fb1, BPFallingBlock fb2) {
		return (fb1.getBounce(vNorm) + fb2.getBounce(vNorm)) * .5f;
	}

	private static float getFriction(BPFallingBlock fb1, BPFallingBlock fb2) {
		return (fb1.getFriction() + fb2.getFriction()) * .5f;
	}

	private void invalidateCollisions(AABB box1, AABB box2, AABB box3, AABB box4) {
		double minX = Math.min(Math.min(box1.minX, box2.minX), Math.min(box3.minX, box4.minX));
		double minY = Math.min(Math.min(box1.minY, box2.minY), Math.min(box3.minY, box4.minY));
		double minZ = Math.min(Math.min(box1.minZ, box2.minZ), Math.min(box3.minZ, box4.minZ));
		double maxX = Math.max(Math.max(box1.maxX, box2.maxX), Math.max(box3.maxX, box4.maxX));
		double maxY = Math.max(Math.max(box1.maxY, box2.maxY), Math.max(box3.maxY, box4.maxY));
		double maxZ = Math.max(Math.max(box1.maxZ, box2.maxZ), Math.max(box3.maxZ, box4.maxZ));
		tree.forEachCollision(minX, minY, minZ, maxX, maxY, maxZ, enqueueInvalidator);
		collisionTree.forEachCollision(minX, minY, minZ, maxX, maxY, maxZ, invalidator);
		while (!collisionsToRemove.isEmpty()) {
			collisionTree.remove(collisionsToRemove.popInt());
		}
	}

	private void invalidateCollision(BPCollisionPair cp, int index) {
		if (cp.isValid()) {
			cp.invalidate();
			enqueue(cp.block1);
			enqueue(cp.block2);
			collisionsToRemove.add(index);
		}
	}

	public void tick() {
		int iterations = 0;
		boolean outOfLimit = false;
		while (!dirtyQueue.isEmpty()) {
			outOfLimit = iterations >= 1000;
			if (outOfLimit) {
				break;
			}
			iterations++;
			collisionTree.clear();
			BPCollisionNode node;
			while ((node = dirtyQueue.pollFirst()) != null) {
				if (dirtySet.remove(node.getIndex())) {
					node.setDirty(false);
					this.currentNode = node;
					var aabb = node.fallingBlock.getBroadAABB();
					tree.forEachCollision(aabb.minX, aabb.minY, aabb.minZ, aabb.maxX, aabb.maxY, aabb.maxZ, collider);
				}
			}
			while (!collisions.isEmpty()) {
				resolveCollision(collisions.dequeue());
			}
		}
		if (iterations > 10) {
			System.out.println(iterations);
		}
		if (!outOfLimit) {
			tree.forEach((n, i) -> {
				var fb = n.fallingBlock;
				var cr = n.getBlockCollision();
				if (cr != null) {
					fb.collideBlock(cr, fb.getDeltaMovement(), n.getLimitedTravel());
					n.addTravel(cr.tHit());
				} else {
					fb.doMove(n.getLimitedTravel());
					n.addTravel(1);
				}
			});
		}
	}

}
