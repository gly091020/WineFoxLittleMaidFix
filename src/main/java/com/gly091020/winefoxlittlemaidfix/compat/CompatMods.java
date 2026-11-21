package com.gly091020.winefoxlittlemaidfix.compat;

import net.neoforged.fml.loading.LoadingModList;

public enum CompatMods {
    MORE_ANIMATION("moreanimation");

    final String modID;
    final boolean isLoaded;
    CompatMods(String modID){
        this.modID = modID;
        this.isLoaded = LoadingModList.get().getModFileById(modID) != null;
    }

    public String getModID() {
        return modID;
    }

    public boolean isLoaded() {
        return isLoaded;
    }
}
