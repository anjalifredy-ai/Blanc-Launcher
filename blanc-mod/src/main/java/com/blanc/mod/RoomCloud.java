package com.blanc.mod;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Blanc Cloud client: a room code is a Blanc name that always points at the host's newest address. */
public final class RoomCloud {
    private static final String BASE = "https://xsqdjnbjzlcxzbgruutt.supabase.co";
    // Public publishable key; the database only exposes the blanc_* functions.
    private static final String KEY = "sb_publishable_UXFNH-BRJeojOlm4ZWTb3g_x_EE2EAc";

    private static String rpc(String fn, String json) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(BASE + "/rest/v1/rpc/" + fn).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setDoOutput(true);
            c.setRequestProperty("apikey", KEY);
            c.setRequestProperty("Authorization", "Bearer " + KEY);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = c.getOutputStream()) { o.write(json.getBytes(StandardCharsets.UTF_8)); }
            if (c.getResponseCode() / 100 != 2) return null;
            String s = new String(c.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) s = s.substring(1, s.length() - 1);
            return s.equals("null") || s.isEmpty() ? null : s;
        } catch (IOException e) {
            return null;
        }
    }

    private static String q(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }

    /** "claimed", "ok", "taken", "bad" or null when offline. */
    public static String publish(String code, String token, String address) {
        return rpc("blanc_publish", "{\"p_name\":" + q(code.toLowerCase()) + ",\"p_token\":" + q(token) + ",\"p_address\":" + q(address) + "}");
    }

    /** The host's current address, or null if the code is unknown or we are offline. */
    public static String resolve(String code) {
        return rpc("blanc_resolve", "{\"p_name\":" + q(code.toLowerCase()) + "}");
    }

    private RoomCloud() {}
}
