package aerix.client.mod;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Adapts launcher-served animated capes to the skin-asset API the newer clients use.
 *
 * A player without a Mojang cape has no cape texture to animate, so this bridge replaces the
 * {@code PlayerSkin} the game builds for the local player with one whose cape asset points at a
 * texture id this mod owns, then feeds that texture the launcher's animated frames. Members are
 * looked up by several names at once (Mojang-mapped first, intermediary second), the record's
 * components are matched by name rather than by position, and a failure is retried and reported
 * through {@link #status()} instead of swallowed - a single renamed accessor is what used to make
 * capes silently never appear at all.
 */
final class ModernCapeBridge {
    private final ClassLoader loader;
    private final boolean named;
    private boolean resolved;
    private long retryAfter;
    private long lastFailureLog;
    private String failure = "";
    private int attempts;
    private Field playerField, skinLookupField;
    private Method playerInfo, infoSkin, getManager, texGet, texRegister, texRelease;
    private Method imageRead, imageCopy, dynPixels, dynUpload;
    private Constructor<?> textureConstructor, skinConstructor;
    private Object[] skinComponents;
    private Method recordIsRecord, recordComponents, componentAccessor, componentName;
    private Method[] skinAccessors;
    private int capeComponent = -1;
    private Object capeId, capeAsset, activeInfo, activeManager, activeTexture;
    /** Why the skin itself could not be rebuilt, once the handles were already good. */
    private String skinFailure;
    private Supplier<?> installedLookup, originalLookup;
    private final List<byte[]> frameBytes = new ArrayList<byte[]>();
    private final List<Object> frameImages = new ArrayList<Object>();
    private long frameStamp = -1L;
    private int frameIndex;

    // ---- other players' looks (skin + animated cape fetched by name) ----
    private Method idFromPath;
    private Constructor<?> idCtor, assetCtor;
    private Method connGetter, onlinePlayers, profileGetter, profileName;
    private int bodyComponent = -1, elytraComponent = -1, modelComponent = -1;
    private boolean othersResolved;
    private long othersRetry;
    private String othersFailure = "";
    private final Map<Object, Look> looks = new HashMap<Object, Look>();
    private final Map<String, Remote> remotes = new HashMap<String, Remote>();
    private ExecutorService fetcher;
    private int othersApplied;

    private static final class Remote {
        volatile boolean ready;
        volatile boolean missing;
        boolean slim;
        byte[] skin;
        final List<byte[]> frames = new ArrayList<byte[]>();
        long at = System.currentTimeMillis();
        long stamp = at;
    }

    private final class Look {
        Object info, manager, skinId, capeId, skinAsset, capeAsset, skinTex, capeTex, modelValue;
        final List<Object> frameImgs = new ArrayList<Object>();
        int idx;
        long nextFrame;
        long stamp;
        Supplier<?> original, installed;
    }

    ModernCapeBridge(ClassLoader loader, boolean named) {
        this.loader = loader;
        this.named = named;
    }

    /** One line for the launcher's Client menu: what the cape path is doing right now. */
    String status() {
        if (!resolved) return "not available on this version (" + failure + ")";
        if (frameImages.isEmpty()) return "no cape frames in config/aerix_cape_frames yet";
        if (activeTexture == null) return "waiting for the player to load in";
        // A skin that cannot be rebuilt looks exactly like a cape that is not wanted, so the reason
        // is carried into the sentence rather than left in a log nobody opens.
        if (skinFailure != null)
            return "frames live, skin override failed: " + skinFailure;
        return "animating " + frameImages.size() + " frames" + othersStatus();
    }

    private String othersStatus() {
        if (!othersFailure.isEmpty()) return "; other players: " + othersFailure;
        return "; other players' looks applied: " + othersApplied;
    }

    void tick(Object minecraft, File runDir) {
        try { tickOthers(minecraft); } catch (Throwable ignored) { }
        long now = System.currentTimeMillis();
        if (now < retryAfter) return;
        try {
            if (!resolved) resolve();
            Object player = playerField.get(minecraft);
            if (player == null) { detach(); return; }
            Object info = playerInfo.invoke(player);
            Object manager = getManager.invoke(minecraft);
            if (info == null || manager == null) { detach(); return; }
            if ((activeInfo != null && activeInfo != info) ||
                    (activeManager != null && activeManager != manager)) detach();
            reloadFrames(runDir);
            if (frameImages.isEmpty()) { detach(); return; }

            infoSkin.invoke(info);
            Object lookup = skinLookupField.get(info);
            if (!(lookup instanceof Supplier)) return;
            if (activeTexture == null || activeManager != manager || texGet.invoke(manager, capeId) != activeTexture) {
                Object ownedImage = imageRead.invoke(null, new ByteArrayInputStream(frameBytes.get(frameIndex)));
                Object texture;
                try {
                    texture = textureConstructor.newInstance((Supplier<String>) () -> "aerix_cape", ownedImage);
                } catch (Throwable failure) {
                    close(ownedImage);
                    throw failure;
                }
                try {
                    texRegister.invoke(manager, capeId, texture);
                } catch (Throwable failure) {
                    close(texture);
                    throw failure;
                }
                activeManager = manager;
                activeTexture = texture;
            } else {
                frameIndex = (frameIndex + 1) % frameImages.size();
                Object pixels = dynPixels.invoke(activeTexture);
                imageCopy.invoke(pixels, frameImages.get(frameIndex));
                dynUpload.invoke(activeTexture);
            }
            if (info != activeInfo || lookup != installedLookup) {
                originalLookup = (Supplier<?>) lookup;
                installedLookup = new CapeLookup(originalLookup);
                skinLookupField.set(info, installedLookup);
                activeInfo = info;
            }
        } catch (Throwable error) {
            // A missing handle is retried instead of given up on: the class it lives on may not be
            // loaded yet this early in the launch, and quitting forever is what hid capes.
            if (!resolved) {
                attempts++;
                retryAfter = now + Math.min(30_000L, 1_500L * attempts);
            } else {
                retryAfter = now + 2_000L;
            }
            failure = brief(error);
            detach();
            if (now - lastFailureLog >= 30_000L) {
                lastFailureLog = now;
                System.err.println("Aerix Client: cape animation unavailable: " + error);
            }
        }
    }

    private void resolve() throws Exception {
        Class<?> mc = load("net.minecraft.client.Minecraft", "net.minecraft.class_310");
        Class<?> player = load("net.minecraft.client.player.AbstractClientPlayer", "net.minecraft.class_742");
        Class<?> info = load("net.minecraft.client.multiplayer.PlayerInfo", "net.minecraft.class_640");
        Class<?> skin = load("net.minecraft.world.entity.player.PlayerSkin", "net.minecraft.class_8685");
        Class<?> identifier = load("net.minecraft.resources.Identifier", "net.minecraft.resources.ResourceLocation",
                "net.minecraft.class_2960");
        Class<?> asset = load("net.minecraft.core.ClientAsset$ResourceTexture",
                "net.minecraft.class_12079$class_10726");
        Class<?> manager = load("net.minecraft.client.renderer.texture.TextureManager", "net.minecraft.class_1060");
        Class<?> abstractTexture = load("net.minecraft.client.renderer.texture.AbstractTexture", "net.minecraft.class_1044");
        Class<?> dynamic = load("net.minecraft.client.renderer.texture.DynamicTexture", "net.minecraft.class_1043");
        Class<?> image = load("com.mojang.blaze3d.platform.NativeImage", "net.minecraft.class_1011");
        playerField = field(mc, "player", "field_1724");
        skinLookupField = field(info, "skinLookup", "field_45607");
        playerInfo = noArgMethod(player, "getPlayerInfo", "method_3123");
        infoSkin = noArgMethod(info, "getSkin", "method_52810");
        getManager = noArgMethod(mc, "getTextureManager", "method_1531");
        texGet = methodWithArgs(manager, new Class<?>[] { identifier }, "getTexture", "method_4619");
        texRegister = methodWithArgs(manager, new Class<?>[] { identifier, abstractTexture }, "register", "method_4616");
        texRelease = methodWithArgs(manager, new Class<?>[] { identifier }, "release", "method_4615");
        imageRead = methodWithArgs(image, new Class<?>[] { InputStream.class }, "read", "method_4309");
        imageCopy = methodWithArgs(image, new Class<?>[] { image }, "copyFrom", "method_4317");
        dynPixels = noArgMethod(dynamic, "getPixels", "method_4525");
        dynUpload = noArgMethod(dynamic, "upload", "method_4524");
        openRecordApi();
        resolveSkinShape(skin);
        textureConstructor = dynamic.getConstructor(Supplier.class, image);
        Object local;
        try {
            Method fromPath = methodWithArgs(identifier, new Class<?>[] { String.class, String.class },
                    "fromNamespaceAndPath", "method_60655");
            local = fromPath.invoke(null, "aerix", "local_cape");
        } catch (NoSuchMethodException noFactory) {
            local = identifier.getConstructor(String.class, String.class).newInstance("aerix", "local_cape");
        }
        capeId = local;
        assetCtor = asset.getConstructor(identifier, identifier);
        capeAsset = assetCtor.newInstance(capeId, capeId);
        try {
            idFromPath = methodWithArgs(identifier, new Class<?>[] { String.class, String.class },
                    "fromNamespaceAndPath", "method_60655");
        } catch (NoSuchMethodException noFactory) {
            idCtor = identifier.getConstructor(String.class, String.class);
        }
        resolved = true;
    }

    /**
     * Resolves the {@code PlayerSkin} record's components so the cape slot - and only the cape slot -
     * is the one replaced. Records declare their components in canonical-constructor order, which is
     * the one thing that cannot drift between versions.
     */
    private void resolveSkinShape(Class<?> skin) throws Exception {
        Object[] components = recordComponentsOf(skin);
        if (components == null || components.length < 3) {
            resolvePositionalSkin(skin);
            return;
        }
        List<Method> accessors = new ArrayList<Method>();
        Class<?>[] parameterTypes = new Class<?>[components.length];
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < components.length; i++) {
            String name = (String) componentName.invoke(components[i]);
            Method accessor = (Method) componentAccessor.invoke(components[i]);
            if (accessor == null) throw new NoSuchMethodException("accessor for " + name);
            accessor.setAccessible(true);
            accessors.add(accessor);
            parameterTypes[i] = accessor.getReturnType();
            if (names.length() > 0) names.append(',');
            names.append(name);
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("cape")) capeComponent = i;
            if (lower.equals("body")) bodyComponent = i;
            if (lower.contains("elytra")) elytraComponent = i;
            if (lower.equals("model")) modelComponent = i;
        }
        if (capeComponent < 0) {
            // The names are the diagnosis: a component nobody thought to call "cape" is a version
            // this bridge has not been told about, and a silent skip is what hid capes for a year.
            throw new NoSuchFieldException("no cape component in " + skin.getSimpleName() +
                    " (" + names + ')');
        }
        skinConstructor = skin.getConstructor(parameterTypes);
        skinComponents = components;
        skinAccessors = accessors.toArray(new Method[0]);
    }

    /**
     * Opens the record API if the running JVM has one.
     *
     * This module is built for Java 8 and older Minecraft runtimes still boot on it, so
     * {@code java.lang.reflect.RecordComponent} cannot be named in the source: it is looked up here,
     * and a JVM without records simply takes the pre-record path below instead of failing to load.
     */
    private void openRecordApi() {
        try {
            Class<?> component = Class.forName("java.lang.reflect.RecordComponent", false, loader);
            Method isRecord = Class.class.getMethod("isRecord");
            Method components = Class.class.getMethod("getRecordComponents");
            Method accessor = component.getMethod("getAccessor");
            Method name = component.getMethod("getName");
            recordIsRecord = isRecord;
            recordComponents = components;
            componentAccessor = accessor;
            componentName = name;
        } catch (Throwable absent) {
            recordIsRecord = null;
        }
    }

    /** @return the skin class's record components, or null when it is not a record or has no API. */
    private Object[] recordComponentsOf(Class<?> skin) throws Exception {
        if (recordIsRecord == null) return null;
        if (!Boolean.TRUE.equals(recordIsRecord.invoke(skin))) return null;
        return (Object[]) recordComponents.invoke(skin);
    }

    /**
     * Pre-record skin classes keep the order this bridge has always used - body, cape, elytra - with
     * our texture in both cape slots, because the elytra sheet shares it.
     */
    private void resolvePositionalSkin(Class<?> skin) throws Exception {
        skinComponents = null;
        capeComponent = -1;
        Method body = noArgMethod(skin, "body", "comp_1626");
        Method model = noArgMethod(skin, "model", "comp_1629");
        Method secure = noArgMethod(skin, "secure", "comp_1630");
        Class<?> textureType = body.getReturnType();
        skinConstructor = skin.getConstructor(textureType, textureType, textureType,
                model.getReturnType(), secure.getReturnType());
        skinAccessors = new Method[] { body, model, secure };
    }

    /** @return the same skin, with its cape asset pointing at the launcher-served texture. */
    private Object withLocalCape(Object original) throws Exception {
        if (original == null) return null;
        if (skinComponents != null) {
            Object[] arguments = new Object[skinAccessors.length];
            for (int i = 0; i < arguments.length; i++) {
                arguments[i] = i == capeComponent ? capeAsset : skinAccessors[i].invoke(original);
            }
            return skinConstructor.newInstance(arguments);
        }
        Object body = skinAccessors[0].invoke(original);
        Object model = skinAccessors[1].invoke(original);
        Object secure = skinAccessors[2].invoke(original);
        return skinConstructor.newInstance(body, capeAsset, capeAsset, model, secure);
    }

    private void reloadFrames(File runDir) throws Throwable {
        File dir = new File(runDir, "config/aerix_cape_frames");
        File meta = new File(dir, "meta.properties");
        File first = new File(dir, "frame_00.png");
        long stamp = meta.isFile() ? meta.lastModified() : first.isFile() ? first.lastModified() : -1L;
        if (stamp <= 0 || stamp == frameStamp) return;
        List<byte[]> bytes = new ArrayList<byte[]>();
        List<Object> images = new ArrayList<Object>();
        try {
            for (int i = 0; i < 16; i++) {
                File file = new File(dir, String.format(Locale.ROOT, "frame_%02d.png", i));
                if (!file.isFile()) break;
                byte[] frame = read(file);
                Object decoded = imageRead.invoke(null, new ByteArrayInputStream(frame));
                if (decoded == null) throw new IllegalStateException("Cape frame could not be decoded");
                bytes.add(frame);
                images.add(decoded);
            }
            if (images.isEmpty()) return;
        } catch (Throwable error) {
            for (Object image : images) close(image);
            throw error;
        }
        for (Object image : frameImages) close(image);
        frameBytes.clear(); frameBytes.addAll(bytes);
        frameImages.clear(); frameImages.addAll(images);
        frameIndex = 0;
        frameStamp = stamp;
    }

    private void detach() {
        try {
            if (activeInfo != null && skinLookupField.get(activeInfo) == installedLookup)
                skinLookupField.set(activeInfo, originalLookup);
        } catch (Throwable ignored) { }
        try {
            if (activeManager != null && activeTexture != null && texGet.invoke(activeManager, capeId) == activeTexture)
                texRelease.invoke(activeManager, capeId);
        } catch (Throwable ignored) { }
        activeInfo = null; activeManager = null; activeTexture = null;
        installedLookup = null; originalLookup = null;
    }

    private final class CapeLookup implements Supplier<Object> {
        private final Supplier<?> delegate;
        private Object previous, result;
        CapeLookup(Supplier<?> delegate) { this.delegate = delegate; }
        @Override public Object get() {
            Object original = delegate.get();
            if (original == null) return null;
            if (original == previous && result != null) return result;
            try {
                Object skin = withLocalCape(original);
                previous = original; result = skin;
                return skin;
            } catch (Throwable failure) {
                skinFailure = brief(failure);
                return original;
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Other players: skin and animated cape published by their launcher, applied by name.
    // ------------------------------------------------------------------------------------------
    private static final String LOOK_URL = "https://xsqdjnbjzlcxzbgruutt.supabase.co/rest/v1/rpc/blanc_look_get";
    private static final String LOOK_KEY = "sb_publishable_UXFNH-BRJeojOlm4ZWTb3g_x_EE2EAc";

    private Object newId(String path) throws Exception {
        if (idFromPath != null) return idFromPath.invoke(null, "aerix", path);
        return idCtor.newInstance("aerix", path);
    }

    private void resolveOthers() throws Exception {
        Class<?> mc = load("net.minecraft.client.Minecraft", "net.minecraft.class_310");
        Class<?> conn = load("net.minecraft.client.multiplayer.ClientPacketListener", "net.minecraft.class_634");
        Class<?> info = load("net.minecraft.client.multiplayer.PlayerInfo", "net.minecraft.class_640");
        connGetter = noArgMethod(mc, "getConnection", "method_1562");
        onlinePlayers = noArgMethod(conn, "getOnlinePlayers", "method_2880");
        profileGetter = noArgMethod(info, "getProfile", "method_2966");
        Class<?> profile = profileGetter.getReturnType();
        try { profileName = noArgMethod(profile, "name", "getName"); }
        catch (NoSuchMethodException e) { profileName = noArgMethod(profile, "getName", "name"); }
        if (skinComponents == null || bodyComponent < 0) throw new NoSuchFieldException("skin record has no body slot");
        othersResolved = true;
    }

    private void tickOthers(Object mc) throws Exception {
        long now = System.currentTimeMillis();
        if (!resolved || now < othersRetry) return;
        try {
            if (!othersResolved) resolveOthers();
            Object conn = connGetter.invoke(mc);
            if (conn == null) { dropLooks(); return; }
            Object manager = getManager.invoke(mc);
            Object localPlayer = playerField.get(mc);
            Object localInfo = localPlayer == null ? null : playerInfo.invoke(localPlayer);
            Collection<?> infos = (Collection<?>) onlinePlayers.invoke(conn);
            Set<Object> seen = new HashSet<Object>();
            int applied = 0;
            for (Object info : infos) {
                if (info == null || info == localInfo) continue;
                Object profile = profileGetter.invoke(info);
                String name = profile == null ? null : (String) profileName.invoke(profile);
                if (name == null) continue;
                Remote r = remoteFor(name.toLowerCase(Locale.ROOT), now);
                if (r == null || !r.ready || r.missing || r.skin == null) continue;
                seen.add(info);
                Look look = looks.get(info);
                if (look == null || look.manager != manager || look.stamp != r.stamp) {
                    if (look != null) releaseLook(look);
                    look = buildLook(info, manager, name, r);
                    looks.put(info, look);
                }
                animate(look, manager, now);
                applied++;
            }
            for (Object gone : new ArrayList<Object>(looks.keySet())) {
                if (!seen.contains(gone)) { releaseLook(looks.remove(gone)); }
            }
            othersApplied = applied;
            othersFailure = "";
        } catch (Throwable error) {
            othersFailure = brief(error);
            othersRetry = now + 5_000L;
            dropLooks();
        }
    }

    private void dropLooks() {
        for (Look l : new ArrayList<Look>(looks.values())) releaseLook(l);
        looks.clear();
        othersApplied = 0;
    }

    private Remote remoteFor(String name, long now) {
        Remote r = remotes.get(name);
        if (r != null && now - r.at < 90_000L) return r;
        if (r != null && !r.ready) return r;      // fetch in flight
        final Remote fresh = new Remote();
        final boolean first = r == null;
        if (!first) { fresh.at = now; }
        remotes.put(name, fresh);
        if (fetcher == null) {
            fetcher = Executors.newSingleThreadExecutor(runnable -> {
                Thread t = new Thread(runnable, "Blanc-Look-Fetch"); t.setDaemon(true); return t;
            });
        }
        final Remote old = r;
        final String key = name;
        fetcher.execute(() -> fetch(key, fresh, old));
        // Until the new answer lands, keep showing the old one.
        return old != null ? old : fresh;
    }

    private void fetch(String name, Remote into, Remote old) {
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(LOOK_URL).openConnection();
            c.setRequestMethod("POST"); c.setConnectTimeout(6000); c.setReadTimeout(10000); c.setDoOutput(true);
            c.setRequestProperty("apikey", LOOK_KEY); c.setRequestProperty("Authorization", "Bearer " + LOOK_KEY);
            c.setRequestProperty("Content-Type", "application/json");
            c.getOutputStream().write(("{\"p_name\":\"" + name.replaceAll("[^a-z0-9_]", "") + "\"}").getBytes("UTF-8"));
            if (c.getResponseCode() / 100 != 2) { into.missing = true; into.ready = true; return; }
            String body;
            try (java.io.InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) != -1 && out.size() < 900_000) out.write(buf, 0, n);
                body = out.toString("UTF-8").trim();
            }
            if (body.isEmpty() || body.equals("null")) { into.missing = true; into.ready = true; return; }
            if (body.startsWith("\"")) body = body.substring(1, body.length() - 1);
            String[] parts = body.split("\\|");
            if (parts.length < 2) { into.missing = true; into.ready = true; return; }
            into.slim = parts[0].equals("1");
            into.skin = java.util.Base64.getDecoder().decode(parts[1]);
            for (int i = 2; i < parts.length && i < 18; i++) into.frames.add(java.util.Base64.getDecoder().decode(parts[i]));
            // Same content as before keeps the same stamp so nothing is rebuilt for no reason.
            if (old != null && old.skin != null && java.util.Arrays.equals(old.skin, into.skin) && old.frames.size() == into.frames.size()) {
                into.stamp = old.stamp;
            } else into.stamp = System.currentTimeMillis();
            into.ready = true;
        } catch (Throwable t) {
            // Offline or blocked: keep what we had.
            if (old != null) { into.skin = old.skin; into.slim = old.slim; into.frames.addAll(old.frames); into.stamp = old.stamp; into.missing = old.missing; }
            else into.missing = true;
            into.ready = true;
        }
    }

    private Object registerImage(Object manager, Object id, byte[] png) throws Throwable {
        Object image = imageRead.invoke(null, new ByteArrayInputStream(png));
        Object texture;
        try {
            texture = textureConstructor.newInstance((Supplier<String>) () -> "aerix_look", image);
        } catch (Throwable f) { close(image); throw f; }
        try {
            texRegister.invoke(manager, id, texture);
        } catch (Throwable f) { close(texture); throw f; }
        return texture;
    }

    private Look buildLook(Object info, Object manager, String name, Remote r) throws Throwable {
        Look look = new Look();
        look.info = info; look.manager = manager; look.stamp = r.stamp;
        String safe = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_") + "_" + Long.toHexString(r.stamp);
        look.skinId = newId("look_skin_" + safe);
        look.skinTex = registerImage(manager, look.skinId, r.skin);
        look.skinAsset = assetCtor.newInstance(look.skinId, look.skinId);
        if (!r.frames.isEmpty()) {
            look.capeId = newId("look_cape_" + safe);
            look.capeTex = registerImage(manager, look.capeId, r.frames.get(0));
            look.capeAsset = assetCtor.newInstance(look.capeId, look.capeId);
            if (r.frames.size() > 1) {
                for (byte[] f : r.frames) look.frameImgs.add(imageRead.invoke(null, new ByteArrayInputStream(f)));
            }
        }
        if (modelComponent >= 0) {
            Object[] values = skinAccessors[modelComponent].getReturnType().getEnumConstants();
            if (values != null) {
                for (Object v : values) {
                    if (String.valueOf(v).equalsIgnoreCase(r.slim ? "slim" : "wide")) look.modelValue = v;
                }
            }
        }
        infoSkin.invoke(info);
        Object lookup = skinLookupField.get(info);
        if (lookup instanceof Supplier) {
            look.original = (Supplier<?>) lookup;
            final Look fl = look;
            look.installed = new Supplier<Object>() {
                private Object prev, res;
                @Override public Object get() {
                    Object original = fl.original.get();
                    if (original == null) return null;
                    if (original == prev && res != null) return res;
                    try {
                        Object[] args = new Object[skinAccessors.length];
                        for (int i = 0; i < args.length; i++) {
                            if (i == bodyComponent) args[i] = fl.skinAsset;
                            else if ((i == capeComponent || i == elytraComponent) && fl.capeAsset != null) args[i] = fl.capeAsset;
                            else if (i == modelComponent && fl.modelValue != null) args[i] = fl.modelValue;
                            else args[i] = skinAccessors[i].invoke(original);
                        }
                        prev = original; res = skinConstructor.newInstance(args);
                        return res;
                    } catch (Throwable f) { othersFailure = brief(f); return original; }
                }
            };
            skinLookupField.set(info, look.installed);
        }
        return look;
    }

    private void animate(Look look, Object manager, long now) throws Throwable {
        if (look.frameImgs.size() < 2 || look.capeTex == null || now < look.nextFrame) return;
        look.nextFrame = now + 95L;
        look.idx = (look.idx + 1) % look.frameImgs.size();
        Object pixels = dynPixels.invoke(look.capeTex);
        imageCopy.invoke(pixels, look.frameImgs.get(look.idx));
        dynUpload.invoke(look.capeTex);
    }

    private void releaseLook(Look look) {
        if (look == null) return;
        try {
            if (look.info != null && look.installed != null && skinLookupField.get(look.info) == look.installed)
                skinLookupField.set(look.info, look.original);
        } catch (Throwable ignored) { }
        try { if (look.skinId != null) texRelease.invoke(look.manager, look.skinId); } catch (Throwable ignored) { }
        try { if (look.capeId != null) texRelease.invoke(look.manager, look.capeId); } catch (Throwable ignored) { }
        for (Object img : look.frameImgs) close(img);
        look.frameImgs.clear();
    }

    private Class<?> load(String... names) throws ClassNotFoundException {
        String[] ordered = prefer(names);
        ClassNotFoundException last = null;
        for (int i = 0; i < ordered.length; i++) {
            try {
                return Class.forName(ordered[i], false, loader);
            } catch (ClassNotFoundException missing) {
                last = missing;
            }
        }
        throw last;
    }

    /**
     * @return the candidate names in the order this runtime should be asked in.
     *
     * A dev client and an intermediary client are not the same classes, and a {@code Field} or
     * {@code Method} read from one cannot be applied to an object of the other. Asking for the
     * mapping the client was built with first - and only then the other - is what keeps the two
     * worlds apart; trying every name in a fixed order resolves the wrong class on a runtime where
     * both exist, which is exactly what a bridge with both fixtures on its classpath does.
     */
    private String[] prefer(String... names) {
        if (named || names.length < 2) return names;
        String[] reversed = new String[names.length];
        for (int i = 0; i < names.length; i++) reversed[i] = names[names.length - 1 - i];
        return reversed;
    }

    private Field field(Class<?> type, String... names) throws Exception {
        String[] ordered = prefer(names);
        Exception last = null;
        for (int i = 0; i < ordered.length; i++) {
            try {
                Field found = type.getDeclaredField(ordered[i]);
                found.setAccessible(true);
                return found;
            } catch (NoSuchFieldException missing) {
                last = missing;
            }
        }
        throw last;
    }

    /** @return the first named no-argument method the type declares, walking its supertypes. */
    private Method noArgMethod(Class<?> type, String... names) throws Exception {
        String[] ordered = prefer(names);
        NoSuchMethodException last = null;
        for (int i = 0; i < ordered.length; i++) {
            Class<?> current = type;
            while (current != null && current != Object.class) {
                try {
                    Method found = current.getDeclaredMethod(ordered[i]);
                    if (found.getParameterTypes().length != 0) break;
                    found.setAccessible(true);
                    return found;
                } catch (NoSuchMethodException missing) {
                    last = missing;
                    current = current.getSuperclass();
                }
            }
        }
        throw last == null ? new NoSuchMethodException(prefer(names)[0]) : last;
    }

    private Method methodWithArgs(Class<?> type, Class<?>[] arguments, String... names) throws Exception {
        String[] ordered = prefer(names);
        NoSuchMethodException last = null;
        for (int i = 0; i < ordered.length; i++) {
            try {
                Method found = type.getMethod(ordered[i], arguments);
                found.setAccessible(true);
                return found;
            } catch (NoSuchMethodException missing) {
                last = missing;
            }
        }
        throw last;
    }

    private static String brief(Throwable error) {
        if (error == null) return "";
        String message = error.getMessage();
        String text = error.getClass().getSimpleName() + (message == null ? "" : ": " + message);
        return text.length() <= 160 ? text : text.substring(0, 160);
    }

    private static void close(Object value) {
        if (value instanceof AutoCloseable) try { ((AutoCloseable) value).close(); } catch (Exception ignored) { }
    }

    private static byte[] read(File file) throws Exception {
        try (InputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }
}
