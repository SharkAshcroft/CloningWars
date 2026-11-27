package com.clonewars.streamend.clone;

import java.util.Collection;
import java.util.Optional;

import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.skin.SkinResult;
import com.clonewars.streamend.skin.TexturesJson;
import com.mojang.authlib.properties.Property;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;

/**
 * A genetic sample: who to clone and what they look like, as stored on a Genetic Sampler. It holds only public
 * profile data (a name, a provider and a skin snapshot), never anything private. The snapshot means a clone can be
 * made later even if the player is offline or the skin service is down. A damaged or invalid sample fails the codec and
 * is dropped when the item loads instead of crashing anything.
 *
 * @param provider normalised skin provider id the name belongs to ("server", "mojang", ...)
 * @param name     player name (or URL for custom skins)
 * @param skinUrl  skin snapshot URL, empty if none was available when sampling
 * @param slim     slim-arms model for the snapshot
 * @param identity provider-qualified identity of the snapshot, may be empty
 */
public record CloneTemplate(String provider, String name, String skinUrl, boolean slim, String identity) {
    public static final int MAX_FIELD_LENGTH = 512;

    public static final Codec<CloneTemplate> CODEC = RecordCodecBuilder.<CloneTemplate>create(instance -> instance.group(
            Codec.STRING.fieldOf("provider").forGetter(CloneTemplate::provider),
            Codec.STRING.fieldOf("name").forGetter(CloneTemplate::name),
            Codec.STRING.optionalFieldOf("skin_url", "").forGetter(CloneTemplate::skinUrl),
            Codec.BOOL.optionalFieldOf("slim", false).forGetter(CloneTemplate::slim),
            Codec.STRING.optionalFieldOf("identity", "").forGetter(CloneTemplate::identity)
    ).apply(instance, CloneTemplate::new)).validate(template ->
            template.isValid() ? DataResult.success(template) : DataResult.error(() -> "invalid clone template"));

    public static final StreamCodec<ByteBuf, CloneTemplate> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, CloneTemplate::provider,
            ByteBufCodecs.STRING_UTF8, CloneTemplate::name,
            ByteBufCodecs.STRING_UTF8, CloneTemplate::skinUrl,
            ByteBufCodecs.BOOL, CloneTemplate::slim,
            ByteBufCodecs.STRING_UTF8, CloneTemplate::identity,
            CloneTemplate::new);

    public boolean isValid() {
        return provider != null && provider.matches("[a-z0-9_]{1,24}")
                && name != null && !name.isBlank() && name.length() <= MAX_FIELD_LENGTH && noControlChars(name)
                && skinUrl != null && skinUrl.length() <= MAX_FIELD_LENGTH && (skinUrl.isEmpty() || skinUrl.startsWith("http"))
                && identity != null && identity.length() <= MAX_FIELD_LENGTH;
    }

    private static boolean noControlChars(String text) {
        return text.chars().noneMatch(Character::isISOControl);
    }

    /** The skin snapshot as a lookup result, if the sample carries one. */
    public Optional<SkinResult> snapshot() {
        if (skinUrl.isEmpty()) {
            return Optional.empty();
        }
        SkinResult result = SkinResult.ok(provider, identity.isEmpty() ? provider + ":" + name : identity, name, skinUrl, slim);
        return result.hasTexture() ? Optional.of(result) : Optional.empty();
    }

    /** Sample from a player on this server: their public name plus whatever skin the server already holds for them. */
    public static CloneTemplate forPlayer(ServerPlayer player) {
        String name = player.getGameProfile().getName();
        Collection<Property> properties = player.getGameProfile().getProperties().get("textures");
        String url = "";
        boolean slim = false;
        if (!properties.isEmpty()) {
            Optional<TexturesJson.SkinTexture> texture = TexturesJson.parseBase64(properties.iterator().next().value());
            if (texture.isPresent()) {
                url = texture.get().url();
                slim = texture.get().slim();
            }
        }
        return new CloneTemplate("server", name, url, slim, "server:" + name);
    }

    /** Rebuilds the sample an embryo was made from, out of a frozen body (used when an incubating tank is destroyed). */
    public static CloneTemplate fromBody(net.minecraft.nbt.CompoundTag body, String fallbackName) {
        String request = body.getString("SkinRequest");
        int bar = request.indexOf('|');
        String provider = bar > 0 ? request.substring(0, bar) : "auto";
        String name = bar > 0 ? request.substring(bar + 1) : fallbackName;
        CloneTemplate template = new CloneTemplate(provider, name, body.getString("SkinUrl"),
                body.getBoolean("SkinSlim"), body.getString("SkinIdentity"));
        return template.isValid() ? template : new CloneTemplate("auto", CloneNames.sanitize(fallbackName), "", false, "");
    }

    /** Sample from one of the player's own clones: the same skin request and snapshot. */
    public static CloneTemplate fromClone(CloneEntity clone) {
        String request = clone.getSkinRequest();
        int bar = request.indexOf('|');
        String provider = bar > 0 ? request.substring(0, bar) : "auto";
        String name = bar > 0 ? request.substring(bar + 1) : clone.getName().getString();
        return new CloneTemplate(provider, name, clone.getSkinUrl(), clone.isSlimSkin(), clone.getSkinIdentity());
    }
}
