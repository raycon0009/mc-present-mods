package dev.mcpresent.sharedtemplate.mixin;

import java.util.LinkedHashSet;
import java.util.Set;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.mcpresent.sharedtemplate.sync.PackInjector;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;

@Mixin(PackRepository.class)
public abstract class PackRepositoryMixin {
	@Shadow
	@Final
	@Mutable
	private Set<RepositorySource> sources;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void sharedtemplate$addVirtualPacks(RepositorySource[] repositorySources, CallbackInfo ci) {
		// Only touch real vanilla repositories: they always contain the built-in
		// "vanilla" pack source, which tells us whether this is data or assets.
		PackType type = null;
		for (RepositorySource source : this.sources) {
			if (source instanceof BuiltInPackSource builtIn) {
				type = ((BuiltInPackSourceAccessor) builtIn).sharedtemplate$getPackType();
				break;
			}
		}
		if (type == null) {
			return;
		}
		Set<RepositorySource> extended = new LinkedHashSet<>(this.sources);
		extended.add(PackInjector.delegate(type));
		this.sources = extended;
	}
}
