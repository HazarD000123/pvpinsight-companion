package com.terraformersmc.modmenu.api;

/** Compile-time stub of Mod Menu's API; the real interface is supplied by Mod Menu at runtime. */
public interface ModMenuApi {
	default ConfigScreenFactory<?> getModConfigScreenFactory() {
		return screen -> null;
	}
}
