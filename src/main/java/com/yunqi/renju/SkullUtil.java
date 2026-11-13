package com.yunqi.renju;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/**
 * 自定义头颅工具：按纹理哈希构造玩家头颅物品。
 * 与 Roulette 筹码同源：纹理由 Mojang 服务器分发，客户端无需资源包。
 */
public final class SkullUtil {

    private SkullUtil() {
    }

    /** 用 textures.minecraft.net 的纹理哈希生成一个头颅物品。 */
    public static ItemStack skull(String hash) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        if (meta == null) return item;
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/" + hash + "\"}}}";
        PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(hash.getBytes(StandardCharsets.UTF_8)), null);
        profile.setProperty(new ProfileProperty("textures",
                Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8))));
        meta.setPlayerProfile(profile);
        item.setItemMeta(meta);
        return item;
    }
}
