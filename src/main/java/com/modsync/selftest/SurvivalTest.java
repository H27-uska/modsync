package com.modsync.selftest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 模拟“游戏 JVM 派生应用器后自己退出”，用来验证子进程不会被一起带走。 */
public final class SurvivalTest {
    public static void main(String[] args) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();
        String cp = Path.of(SurvivalTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        Process child = new ProcessBuilder(java, "-cp", cp, "com.modsync.selftest.Sleeper", "6000").start();
        Files.writeString(Path.of(args[0]), Long.toString(child.pid()), StandardCharsets.UTF_8);
    }
}
