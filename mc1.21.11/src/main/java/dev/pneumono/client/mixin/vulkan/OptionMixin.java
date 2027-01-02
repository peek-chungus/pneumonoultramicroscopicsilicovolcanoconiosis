package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.vulkan.VideoRow;
import net.vulkanmod.config.option.Option;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.function.Supplier;

@Mixin(value = Option.class, remap = false)
abstract class OptionMixin<T> implements VideoRow {
	@Shadow protected Supplier<T> valueSupplier;
	@Shadow protected T value;

	@Shadow
	public abstract void setNewValue(T value);

	@Override
	public void pneumono$read() {
		value = valueSupplier.get();
		setNewValue(value);
	}
}
