package com.opeshealth.medisentria.foundation;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/** Where this server may connect out to: a real HTTPS address on the public internet, unless the operator says the destination is on a private network. */
public final class OutboundAddress {
    private OutboundAddress() {}

    /** Start-up check of a configured address. Loopback HTTP is only for tests against a local synthetic receiver. */
    public static URI https(String value, boolean allowLoopbackHttp) {
        URI uri;
        try { uri = URI.create(value == null ? "" : value.trim()); } catch (RuntimeException ex) { throw new IllegalStateException("The address is not a valid URL"); }
        String host = uri.getHost();
        boolean loopback = "127.0.0.1".equals(host) || "localhost".equals(host);
        if (host == null || host.endsWith(".invalid") || uri.getRawUserInfo() != null || uri.getRawFragment() != null
            || !("https".equalsIgnoreCase(uri.getScheme()) || (allowLoopbackHttp && loopback && "http".equalsIgnoreCase(uri.getScheme()))))
            throw new IllegalStateException("The address must be a plain https:// URL without a user name or password in it");
        return uri;
    }

    /** Checked before every connection, because what a name points to can change. Every address the name has must be public. */
    public static boolean isPublic(String host) throws UnknownHostException {
        for (InetAddress a : InetAddress.getAllByName(host)) if (!isPublic(a)) return false;
        return true;
    }
    static boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return false;
        byte[] b = a.getAddress();
        int x = b[0] & 0xff, y = b[1] & 0xff;
        if (a instanceof Inet6Address) {
            if ((x & 0xfe) == 0xfc) return false; // unique local
            if (x == 0x20 && y == 0x02) return false; // 6to4 and NAT64 carry an IPv4 address that could be private
            if (x == 0x20 && y == 0x01 && b[2] == 0 && b[3] == 0) return false; // Teredo
            return !(x == 0 && (y == 0x64 || y == 0));
        }
        return !(x == 0 || x >= 240 || (x == 100 && y >= 64 && y < 128) || (x == 192 && y == 0 && b[2] == 0) || (x == 198 && (y == 18 || y == 19)));
    }
}
