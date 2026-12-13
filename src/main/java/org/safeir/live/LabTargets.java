package org.safeir.live;

import java.util.Map;

public final class LabTargets {
    private LabTargets() {}

    private static final Map<String, String> HOSTS = Map.of(
        "orders", "http://orders:8080",
        "payments", "http://payments:8080",
        "inventory", "http://inventory:8080");

    public static String host(String service) {
        if (service == null || !HOSTS.containsKey(service)) {
            throw new IllegalArgumentException("Unknown lab service");
        }
        return HOSTS.get(service);
    }


    public static boolean known(String service) {
        return service != null && HOSTS.containsKey(service);
    }
}
