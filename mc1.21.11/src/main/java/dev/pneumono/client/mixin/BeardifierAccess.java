package dev.pneumono.client.mixin;

import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** Adds and takes away ground around buildings: see {@link dev.pneumono.client.early.Buildings}. */
@Mixin(Beardifier.class)
public interface BeardifierAccess {
	/** Everything outside of it stays as it is. */
	@Accessor("affectedBox") @Nullable BoundingBox pneumono$around();

	@Accessor("pieces") List<Beardifier.Rigid> pneumono$parts();

	@Accessor("junctions") List<JigsawJunction> pneumono$joints();

	/** How much ground a part adds around itself. */
	@Invoker("getBuryContribution")
	static double pneumono$bury(double x, double y, double z) {
		throw new AssertionError();
	}

	/** How much ground a part adds below itself, and takes away above. */
	@Invoker("getBeardContribution")
	static double pneumono$carry(int x, int y, int z, int aboveGround) {
		throw new AssertionError();
	}
}
