package com.modsync.selftest;

public final class Sleeper {
    public static void main(String[] args) throws Exception {
        long ms = args.length > 0 ? Long.parseLong(args[0]) : 2000L;
        Thread.sleep(ms);
    }
}
