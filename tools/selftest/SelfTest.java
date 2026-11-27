package com.clonewars.streamend.skin;

import com.clonewars.streamend.clone.CloneNames;
import com.clonewars.streamend.clone.CloneState;

import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.List;

/**
 * Checks the Minecraft-free parts of the skin system: URL/SSRF validation, address ranges, host allowlist,
 * PNG header check, the bounded cache, the clone state machine, name sanitising, provider backoff and the disk cache. Run with tools/selftest/run.sh (needs only a JDK 21).
 */
public class SelfTest {
    static int pass, fail;
    static void check(String name, boolean ok) { if (ok) pass++; else { fail++; System.out.println("FAIL: " + name); } }

    static String outcome(String url) {
        try { return "ACCEPTED " + UrlValidator.validate(url); } catch (java.io.IOException e) { return e.getMessage(); }
    }
    static void rejects(String url) {
        String r = outcome(url);
        check("rejects " + url + " (got: " + r + ")", !r.startsWith("ACCEPTED") && !r.equals("unknown host"));
    }
    static boolean restricted(int... b) throws Exception {
        byte[] a = new byte[b.length]; for (int i = 0; i < b.length; i++) a[i] = (byte) b[i];
        return UrlValidator.isRestricted(InetAddress.getByAddress(a));
    }
    /** Minimal PNG: signature + IHDR header is all PngInfo reads. */
    static byte[] png(int w, int h) {
        byte[] d = new byte[33];
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        System.arraycopy(sig, 0, d, 0, 8);
        d[11] = 13; d[12] = 'I'; d[13] = 'H'; d[14] = 'D'; d[15] = 'R';
        for (int i = 0; i < 4; i++) { d[16 + i] = (byte) (w >>> (24 - 8 * i)); d[20 + i] = (byte) (h >>> (24 - 8 * i)); }
        return d;
    }

    public static void main(String[] args) throws Exception {
        for (String u : List.of("http://localhost/x", "https://localhost/x", "https://a.localhost/x", "https://127.0.0.1/x",
                "https://10.0.0.1/", "https://2130706433/", "https://0x7f000001/", "https://[::1]/", "https://[fe80::1]/",
                "https://user:pw@example.com/", "https://example.com:8443/", "http://example.com:8080/", "ftp://example.com/x",
                "file:///etc/passwd", "https://intranet/x", "https://printer.local/x", "https://169.254.169.254/latest/meta-data",
                "https://192.168.0.1/", "https://foo.internal/", "", "   ", "not a url", "https://" + "a".repeat(600) + ".com/"))
            rejects(u);
        check("null rejected", outcome(null).equals("invalid URL"));
        for (String u : List.of("https://textures.minecraft.net/texture/abc", "http://skinsystem.ely.by/skins/Nick.png", "https://example.com:443/a.png")) {
            String r = outcome(u);   // passes all pre-DNS checks; without internet it ends at "unknown host"
            check("public host passes pre-DNS checks: " + u + " (got: " + r + ")", r.equals("unknown host") || r.startsWith("ACCEPTED"));
        }
        check("127.0.0.1", restricted(127,0,0,1));   check("10.x", restricted(10,1,2,3));
        check("172.16", restricted(172,16,0,1));      check("192.168", restricted(192,168,1,1));
        check("169.254", restricted(169,254,1,1));    check("CGNAT 100.64", restricted(100,64,0,1));
        check("0.x", restricted(0,1,2,3));            check("198.18", restricted(198,18,0,1));
        check("240/4", restricted(240,0,0,1));        check("multicast", restricted(224,0,0,1));
        check("::1", restricted(0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1));
        check("fc00::", restricted(0xfc,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1));
        check("fd00::", restricted(0xfd,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1));
        check("fe80::", restricted(0xfe,0x80,0,0,0,0,0,0,0,0,0,0,0,0,0,1));
        check("v4-mapped loopback", restricted(0,0,0,0,0,0,0,0,0,0,0xff,0xff,127,0,0,1));
        check("public 8.8.8.8 allowed", !restricted(8,8,8,8));
        check("public 172.32 allowed", !restricted(172,32,0,1));
        check("public 100.63 allowed", !restricted(100,63,0,1));
        check("public 198.20 allowed", !restricted(198,20,0,1));
        URI ely = URI.create("https://skinsystem.ely.by/skins/a.png");
        check("allow exact", UrlValidator.hostAllowed(ely, List.of("skinsystem.ely.by")));
        check("allow parent domain", UrlValidator.hostAllowed(ely, List.of("ely.by")));
        check("not a suffix trick", !UrlValidator.hostAllowed(URI.create("https://evilely.by/a.png"), List.of("ely.by")));
        check("empty list blocks", !UrlValidator.hostAllowed(ely, List.of()));
        check("case-insensitive", UrlValidator.hostAllowed(URI.create("https://SkinSystem.Ely.BY/a.png"), List.of("ELY.BY")));
        check("64x64 ok", PngInfo.read(png(64, 64)).filter(PngInfo::isSkinSized).isPresent());
        check("64x32 ok", PngInfo.read(png(64, 32)).filter(PngInfo::isSkinSized).isPresent());
        check("128x128 not skin-sized", PngInfo.read(png(128, 128)).isPresent() && !PngInfo.read(png(128, 128)).get().isSkinSized());
        check("64x128 not skin-sized", !PngInfo.read(png(64, 128)).get().isSkinSized());
        check("garbage rejected", PngInfo.read("not a png at all, just some bytes 0123".getBytes()).isEmpty());
        check("truncated rejected", PngInfo.read(java.util.Arrays.copyOf(png(64, 64), 20)).isEmpty());
        check("null/empty rejected", PngInfo.read(null).isEmpty() && PngInfo.read(new byte[0]).isEmpty());
        check("ok result has texture", SkinResult.ok("mojang", "mojang:x", "N", "https://textures.minecraft.net/texture/a", false).hasTexture());
        check("ok with empty url fails", !SkinResult.ok("mojang", "x", "N", "", false).hasTexture());
        check("ok with 600-char url fails", !SkinResult.ok("mojang", "x", "N", "https://a.com/" + "x".repeat(600), false).hasTexture());
        check("failure has no texture", !SkinResult.failure("m", SkinStatus.NOT_FOUND, "d").hasTexture());
        SkinCache c = new SkinCache();
        SkinResult good = SkinResult.ok("mojang", "mojang:1", "A", "https://textures.minecraft.net/texture/a", false);
        c.put("k1", good, 3);
        check("fresh hit", c.fresh("k1", Duration.ofMinutes(5)).isPresent());
        check("expired by ttl", c.fresh("k1", Duration.ofMillis(-1)).isEmpty());
        check("stale survives expiry", c.stale("k1").isPresent());
        c.put("miss", SkinResult.failure("mojang", SkinStatus.NOT_FOUND, "x"), 3);
        check("negative fresh", c.fresh("miss", Duration.ofMinutes(5)).isPresent());
        check("negative is never a stale skin", c.stale("miss").isEmpty());
        for (int i = 0; i < 10; i++) c.put("e" + i, good, 3);
        check("bounded to max (size=" + c.size() + ")", c.size() == 3);
        c.fresh("e9", Duration.ofMinutes(5)); c.put("new", good, 3);
        check("LRU keeps recently used", c.stale("e9").isPresent());

        // ---- CloneState machine ----
        for (CloneState st : CloneState.values()) {
            if (st != CloneState.DEAD) check("any state can die: " + st, st.canTransitionTo(CloneState.DEAD));
            check("self transition is a no-op: " + st, st.canTransitionTo(st));
            if (st != CloneState.DEAD) check("DEAD is final: -> " + st, !CloneState.DEAD.canTransitionTo(st));
        }
        check("DEPLOYED -> AUTONOMOUS", CloneState.DEPLOYED.canTransitionTo(CloneState.AUTONOMOUS));
        check("DEPLOYED -> REMOTE_CONTROLLED", CloneState.DEPLOYED.canTransitionTo(CloneState.REMOTE_CONTROLLED));
        check("REMOTE_CONTROLLED -> AUTONOMOUS (resume orders)", CloneState.REMOTE_CONTROLLED.canTransitionTo(CloneState.AUTONOMOUS));
        check("DEPLOYED -> RECALLING -> STORED", CloneState.DEPLOYED.canTransitionTo(CloneState.RECALLING) && CloneState.RECALLING.canTransitionTo(CloneState.STORED));
        check("STORED -> DEPLOYED", CloneState.STORED.canTransitionTo(CloneState.DEPLOYED));
        check("MANUFACTURING -> TEMPLATE (interrupted job keeps the template)", CloneState.MANUFACTURING.canTransitionTo(CloneState.TEMPLATE));
        check("STORED -/-> AUTONOMOUS (must deploy first)", !CloneState.STORED.canTransitionTo(CloneState.AUTONOMOUS));
        check("TEMPLATE -/-> DEPLOYED", !CloneState.TEMPLATE.canTransitionTo(CloneState.DEPLOYED));
        check("INCUBATING -/-> DEPLOYED (must be READY)", !CloneState.INCUBATING.canTransitionTo(CloneState.DEPLOYED));
        check("DEPLOYED -/-> STORED directly (must recall)", !CloneState.DEPLOYED.canTransitionTo(CloneState.STORED));
        Set<CloneState> seen = EnumSet.of(CloneState.TEMPLATE);
        ArrayDeque<CloneState> queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            CloneState cur = queue.poll();
            for (CloneState n : CloneState.values()) if (cur.canTransitionTo(n) && seen.add(n)) queue.add(n);
        }
        check("every state is reachable from TEMPLATE", seen.size() == CloneState.values().length);
        check("hasBody", CloneState.DEPLOYED.hasBody() && CloneState.AUTONOMOUS.hasBody() && CloneState.REMOTE_CONTROLLED.hasBody()
                && CloneState.RECALLING.hasBody() && !CloneState.STORED.hasBody() && !CloneState.INCUBATING.hasBody() && !CloneState.DEAD.hasBody());
        check("limit: template and dead do not count", !CloneState.TEMPLATE.countsTowardLimit() && !CloneState.DEAD.countsTowardLimit()
                && CloneState.STORED.countsTowardLimit() && CloneState.DEPLOYED.countsTowardLimit());
        check("byName tolerant", CloneState.byName("stored") == CloneState.STORED && CloneState.byName("junk") == CloneState.DEPLOYED && CloneState.byName(null) == CloneState.DEPLOYED);

        // ---- CloneNames ----
        check("plain name kept", CloneNames.sanitize("Notch").equals("Notch"));
        check("section sign removed", !CloneNames.sanitize("\u00a74Red\u00a7r Name").contains("\u00a7"));
        check("whitespace collapsed", CloneNames.sanitize("  a   b\t c ").equals("a b c"));
        check("control chars removed", CloneNames.sanitize("a\u0000b\u0007c").equals("abc"));
        check("zero-width removed", CloneNames.sanitize("a\u200Bb").equals("ab"));
        check("empty -> default", CloneNames.sanitize("   ").equals("Clone") && CloneNames.sanitize("").equals("Clone") && CloneNames.sanitize(null).equals("Clone"));
        check("length capped", CloneNames.sanitize("x".repeat(100)).length() == 32);
        String emoji = CloneNames.sanitize("x".repeat(31) + "\uD83D\uDE00\uD83D\uDE00");
        check("cap respects code points (no broken surrogates)", emoji.codePointCount(0, emoji.length()) == 32 && !emoji.endsWith("\uD83D"));
        check("url detection", CloneNames.looksLikeUrl(" HTTPS://x.y/z.png") && CloneNames.looksLikeUrl("http://a") && !CloneNames.looksLikeUrl("Notch"));

        // ---- ProviderBackoff (fake clock) ----
        AtomicLong now = new AtomicLong(1_000_000);
        ProviderBackoff backoff = new ProviderBackoff(now::get);
        backoff.onFailure("mojang"); backoff.onFailure("mojang");
        check("2 failures: not paused", !backoff.isPaused("mojang"));
        backoff.onFailure("mojang");
        check("3rd failure pauses 30s", backoff.isPaused("mojang") && backoff.remainingMillis("mojang") == 30_000);
        now.addAndGet(29_000); check("still paused at 29s", backoff.isPaused("mojang"));
        now.addAndGet(2_000); check("resumes after 31s", !backoff.isPaused("mojang"));
        backoff.onFailure("mojang");
        check("4th failure pauses 60s", backoff.remainingMillis("mojang") == 60_000);
        for (int i = 0; i < 30; i++) backoff.onFailure("mojang");
        check("pause capped at 5 minutes", backoff.remainingMillis("mojang") == 300_000);
        backoff.onSuccess("mojang");
        check("success resets", !backoff.isPaused("mojang"));
        check("providers are independent", !backoff.isPaused("elyby"));
        backoff.onRateLimited("elyby");
        check("rate limit pauses 60s", backoff.remainingMillis("elyby") == 60_000);

        // ---- SkinDiskCache ----
        Path dir = Files.createTempDirectory("clonewars-cache");
        SkinDiskCache disk = new SkinDiskCache(dir, 3, Duration.ofDays(7));
        check("file name is a hash (no traversal)", SkinDiskCache.fileName("../../etc/passwd").matches("[0-9a-f]{40}\\.png"));
        check("miss on empty cache", disk.read("https://a.example/1.png", false).isEmpty());
        disk.write("https://a.example/1.png", png(64, 64));
        check("hit after write", disk.read("https://a.example/1.png", false).isPresent());
        disk.write("https://a.example/junk.png", "not a png".getBytes());
        check("junk is not stored", disk.read("https://a.example/junk.png", true).isEmpty());
        disk.write("https://a.example/big.png", png(128, 128));
        check("wrong size is not stored", disk.read("https://a.example/big.png", true).isEmpty());
        Path file = dir.resolve(SkinDiskCache.fileName("https://a.example/1.png"));
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() - Duration.ofDays(10).toMillis()));
        check("expired file ignored normally", disk.read("https://a.example/1.png", false).isEmpty());
        check("expired file used when the network failed", disk.read("https://a.example/1.png", true).isPresent());
        Files.write(file, "corrupted".getBytes());
        check("corrupted file rejected and removed", disk.read("https://a.example/1.png", true).isEmpty() && !Files.exists(file));
        for (int i = 0; i < 6; i++) { disk.write("https://a.example/p" + i + ".png", png(64, 32)); Thread.sleep(15); }
        long count; try (var st = Files.list(dir)) { count = st.filter(f -> f.toString().endsWith(".png")).count(); }
        check("pruned to the file limit (count=" + count + ")", count == 3);
        check("newest kept, oldest dropped", disk.read("https://a.example/p5.png", true).isPresent() && disk.read("https://a.example/p0.png", true).isEmpty());
        try (var st = Files.list(dir)) { st.forEach(f -> f.toFile().delete()); }
        dir.toFile().delete();

        System.out.println("self-test: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
