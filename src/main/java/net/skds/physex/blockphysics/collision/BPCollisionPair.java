package net.skds.physex.blockphysics.collision;

import lombok.Getter;
import net.skds.physex.blockphysics.BlockPhysicsUtils;


public final class BPCollisionPair {
	public final BPCollisionNode block1;
	public final BPCollisionNode block2;
	public final BlockPhysicsUtils.CollisionResult collision;
	@Getter
	private boolean valid = true;

	public BPCollisionPair(BPCollisionNode block1, BPCollisionNode block2, BlockPhysicsUtils.CollisionResult collision) {
		this.block1 = block1;
		this.block2 = block2;
		this.collision = collision;
	}

	public double priority() {
		return collision.depth() - collision.tHit();
	}

	public void invalidate() {
		this.valid = false;
		this.block1.setBlockCollisionValid(false);
		this.block2.setBlockCollisionValid(false);
	}
}
