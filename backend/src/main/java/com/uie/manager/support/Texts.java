package com.uie.manager.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** 通用小工具。 */
public final class Texts {

    private Texts() {}

    /** 与 Node 版 planHash 对齐：正文归一化后取 sha256 前 12 位。 */
    public static String planHash(String text) {
        FrontMatter.Parsed p = FrontMatter.parse(text);
        String norm = p.body().replace("\r\n", "\n").replaceAll("(?m)[ \t]+$", "").trim();
        return sha256(norm).substring(0, 12);
    }

    public static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 生成安全的标识段（用于 slug / 工单号）。 */
    public static String slugify(String s, int max) {
        if (s == null) return "";
        String out = s.trim()
                .replaceAll("[\\\\/:*?\"<>|]", "")
                .replaceAll("\\s+", "-")
                .replace('_', '-')
                .replaceAll("-{2,}", "-")
                .replaceAll("^-|-$", "");
        if (out.length() > max) out = out.substring(0, max);
        return out;
    }

    public static String nvl(String s) {
        return s == null ? "" : s;
    }

    public static String truncate(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }
}
