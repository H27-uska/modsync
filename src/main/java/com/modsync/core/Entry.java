package com.modsync.core;

import java.util.ArrayList;
import java.util.List;

/** 一个启用中的 mod jar（或其内部多个 mod）的清单条目。 */
public final class Entry {

    /** 相对 mods 目录的路径，统一用 / 分隔。 */
    public String path = "";
    public long size;
    public String sha256 = "";
    /** 客户端专属/可忽略：对方没有也不影响，不自动下载、不自动禁用。 */
    public boolean optional;
    /** 仅用于界面显示的 "modid@version, ..."。 */
    public String mods = "";
    public List<ModRef> modRefs = new ArrayList<>();

    public Entry() {
    }

    public Entry(String path, long size, String sha256, boolean optional, String mods) {
        this.path = path;
        this.size = size;
        this.sha256 = sha256;
        this.optional = optional;
        this.mods = mods;
    }

    public String fileName() {
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }

    public static final class ModRef {
        public String id = "";
        public String version = "";
        public boolean clientOnly;

        public ModRef() {
        }

        public ModRef(String id, String version, boolean clientOnly) {
            this.id = id;
            this.version = version;
            this.clientOnly = clientOnly;
        }
    }
}
