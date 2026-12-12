package com.modsync.core;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** 枚举本机可用的 IPv4，优先蓝牙 PAN 的 169.254，其次家用网的 192.168。 */
public final class NetInfo {

    private NetInfo() {
    }

    public static List<String> ipv4() {
        List<Ip> list = new ArrayList<>();
        for (NetworkInterface ni : interfaces()) {
            try {
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
            } catch (SocketException e) {
                continue;
            }
            for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                if (!(a instanceof Inet4Address) || a.isLoopbackAddress()) {
                    continue;
                }
                list.add(new Ip(a.getHostAddress(), ni.getDisplayName()));
            }
        }
        list.sort(Comparator.comparingInt((Ip ip) -> rank(ip.address)).thenComparing(ip -> ip.address));
        List<String> out = new ArrayList<>();
        for (Ip ip : list) {
            out.add(ip.address);
        }
        return out;
    }

    public static String preferred() {
        List<String> all = ipv4();
        return all.isEmpty() ? null : all.get(0);
    }

    private static int rank(String ip) {
        if (ip.startsWith("169.254.")) {
            return 0;
        }
        if (ip.startsWith("192.168.")) {
            return 1;
        }
        if (ip.startsWith("10.")) {
            return 2;
        }
        if (ip.startsWith("172.")) {
            return 3;
        }
        return 4;
    }

    private static List<NetworkInterface> interfaces() {
        try {
            return Collections.list(NetworkInterface.getNetworkInterfaces());
        } catch (SocketException e) {
            return List.of();
        }
    }

    private static final class Ip {
        final String address;
        final String name;

        Ip(String address, String name) {
            this.address = address;
            this.name = name == null ? "" : name;
        }
    }
}
