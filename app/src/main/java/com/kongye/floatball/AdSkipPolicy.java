package com.kongye.floatball;

import java.util.Locale;
import java.util.regex.Pattern;

/** A timer describes a label. It does not establish that the page is an ad. */
final class AdSkipPolicy {
    static final long WINDOW_MS = 10000;
    private static final Pattern LABEL = Pattern.compile(
            "(?i)(?:([0-9]{1,2})\\s*[s秒]?\\s*)?(跳过(?:广告)?|skip(?:\\s+ad)?)"
                    + "(?:\\s*[(（]?\\s*([0-9]{1,2})\\s*[s秒]?\\s*[)）]?)?");
    private static final Pattern SKIP_ID = Pattern.compile(
            "(?:^|[_-])(?:ad[_-]?skip|skip[_-]?ad|splash[_-]?skip|skip[_-]?splash)(?:$|[_-])");
    private static final Pattern DANGER_ID = Pattern.compile(
            "login|sign[_-]?in|register|permission|privacy|agreement|reward|red[_-]?packet|"
                    + "coupon|promo|tutorial|onboard|download|detail|landing|install|purchase|check[_-]?in");
    private static final Pattern BLOCKED = Pattern.compile(
            "登录|登陆|注册|红包|签到|领券|领取|领奖|福利|活动|抽奖|新用户|新手|隐私|协议|权限|授权|"
                    + "允许访问|允许使用|同意并|开启通知|青少年模式|实名认证|更新版本|"
                    + "(?i)\\b(?:sign[ -]?in|log[ -]?in|privacy|terms of|permission|reward|coupon|register|check[ -]?in)\\b");
    private static final Pattern MARKER = Pattern.compile("(?i)广告|开屏广告|ad|advertisement");
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    private static String clean(CharSequence s) {
        return s == null ? "" : s.toString().trim();
    }

    // -1 means no timer, -2 is a malformed/non-splash label.
    static int seconds(CharSequence raw) {
        if (raw == null || raw.length() > 32) return -2;
        var m = LABEL.matcher(clean(raw));
        if (!m.matches() || (m.group(1) != null && m.group(3) != null)) return -2;
        String timer = m.group(1) != null ? m.group(1) : m.group(3);
        if (timer == null) return -1;
        int value = Integer.parseInt(timer);
        return value >= 1 && value <= 15 ? value : -2;
    }

    static boolean label(String text) { return seconds(text) != -2; }

    static boolean marker(CharSequence value) {
        return value != null && value.length() <= 20 && MARKER.matcher(clean(value)).matches();
    }

    static boolean blocked(CharSequence value) {
        return value != null && BLOCKED.matcher(value).find();
    }

    private static String resource(String id) {
        return id == null ? "" : id.substring(id.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean explicit(String label) {
        return label.contains("广告") || label.toLowerCase(Locale.ROOT).contains("ad");
    }

    static boolean target(CharSequence text, CharSequence description, String viewId, boolean adMarker) {
        String a = clean(text), b = clean(description), id = resource(viewId);
        if (a.isEmpty() && b.isEmpty() || DANGER_ID.matcher(id).find()) return false;
        int ta = a.isEmpty() ? -1 : seconds(a), tb = b.isEmpty() ? -1 : seconds(b);
        if (ta == -2 || tb == -2 || ta >= 0 && tb >= 0 && ta != tb) return false;
        return explicit(a) || explicit(b) || SKIP_ID.matcher(id).find()
                || adMarker && (ta > 0 || tb > 0);
    }

    static boolean corner(int l, int t, int r, int b, int width, int height) {
        return width > 0 && height > 0 && l >= width * .6f && t >= 0 && b <= height * .23f
                && r <= width && r > l && b > t && r - l <= width * .32f && b - t <= height * .07f;
    }

    static boolean within(long now, long started) { return now >= started && now - started < WINDOW_MS; }

    static String identity(CharSequence text, CharSequence description, String id) {
        // Only the countdown may change. Digits in a resource name are significant.
        return DIGITS.matcher(clean(text) + "|" + clean(description)).replaceAll("#") + "|" + id;
    }
}
