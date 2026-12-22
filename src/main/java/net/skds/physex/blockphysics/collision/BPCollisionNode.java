package net.skds.physex.blockphysics.collision;

import lombok.Getter;
import lombok.Setter;
import net.minecraft.world.phys.Vec3;
import net.skds.lib2.shapes.FastAABBTree;
import net.skds.physex.blockphysics.BlockPhysicsUtils;
import net.skds.physex.blockphysics.entity.BPFallingBlock;

public class BPCollisionNode {

	final BPFallingBlock fallingBlock;

	@Getter
	@Setter
	private int index = FastAABBTree.NULL;

	@Getter
	@Setter
	private boolean blockCollisionValid = true;

	@Getter
	@Setter
	private BlockPhysicsUtils.CollisionResult blockCollision;

	@Getter
	private double tickTravel;

	//@Getter
	//private double travelLimit;

	@Getter
	@Setter
	private Vec3 limitedTravel = Vec3.ZERO;

	public BPCollisionNode(BPFallingBlock fallingBlock) {
		this.fallingBlock = fallingBlock;
	}

	public void addTravel(double tHit) {
		tickTravel = Math.min(tickTravel + (1 - tickTravel) * tHit, 1);
	}

	public void resetTravel() {
		tickTravel = 0;
	}

	public Vec3 setTravelLimit(Vec3 move, double limit) {
		return this.limitedTravel = move.scale(limit);
	}

	public double getEffectiveMovability(Vec3 direction) {
		if (fallingBlock.getMass() > 1E7) return 0;
		return 1 / fallingBlock.getMass();
	}
}
