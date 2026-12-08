package com.beyond0.api;

import io.javalin.http.Context;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class Cookies {
    static final String TOKEN = "b0_token";   // HttpOnly: JS cannot read it
    static final String INFO = "b0_info";     // readable by the page: seat, tag, cached status
    static final String STAFF = "b0_staff";   // HttpOnly staff session

    private Cookies() {}

    static void set(Context ctx, String name, String value, long maxAgeSeconds, boolean httpOnly) {
        StringBuilder sb = new StringBuilder()
                .append(name).append('=').append(value)
                .append("; Path=/; Max-Age=").append(maxAgeSeconds)
                .append("; SameSite=Lax");
        if (httpOnly) sb.append("; HttpOnly");
        ctx.res().addHeader("Set-Cookie", sb.toString());
    }

    static void clear(Context ctx, String name) {
        ctx.res().addHeader("Set-Cookie", name + "=; Path=/; Max-Age=0; SameSite=Lax");
    }

    static void clearAll(Context ctx) {
        clear(ctx, TOKEN);
        clear(ctx, INFO);
    }

    static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}