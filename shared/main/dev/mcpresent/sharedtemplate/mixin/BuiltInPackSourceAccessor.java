package dev.mcpresent.sharedtemplate.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.BuiltInPackSource;

@Mixin(BuiltInPackSource.class)
public interface BuiltInPackSourceAccessor {
	@Accessor("packType")
	PackType sharedtemplate$getPackType();
}
