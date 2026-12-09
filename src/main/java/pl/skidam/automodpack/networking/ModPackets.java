package pl.skidam.automodpack.networking;

import static pl.skidam.automodpack_core.Constants.*;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;

import pl.skidam.automodpack.init.Common;
import pl.skidam.automodpack.mixin.core.ServerLoginNetworkHandlerAccessor;
import pl.skidam.automodpack.modpack.GameHelpers;
import pl.skidam.automodpack.networking.client.ClientLoginNetworking;
import pl.skidam.automodpack.networking.content.HandshakePacket;
import pl.skidam.automodpack.networking.packet.DataC2SPacket;
import pl.skidam.automodpack.networking.packet.DataS2CPacket;
import pl.skidam.automodpack.networking.packet.HandshakeC2SPacket;
import pl.skidam.automodpack.networking.packet.HandshakeS2CPacket;
import pl.skidam.automodpack.networking.server.ServerLoginNetworking;
import pl.skidam.automodpack_core.auth.PlayerExcludeList;
import pl.skidam.automodpack_core.config.ConfigUtils;

public class ModPackets {
	public static final Identifier HANDSHAKE = LoginNetworkingIDs.getResourceLocation(LoginNetworkingIDs.HANDSHAKE);
	public static final Identifier DATA = LoginNetworkingIDs.getResourceLocation(LoginNetworkingIDs.DATA);

	public record ConnectionAttempt(InetSocketAddress origin, String expectedFingerprint) {}

	private static ConnectionAttempt connectionAttempt;
	private static final AtomicBoolean loginQueryArrived = new AtomicBoolean();

	public static void setConnectionAttempt(ConnectionAttempt attempt) {
		connectionAttempt = attempt;
		loginQueryArrived.set(false);
	}

	public static ConnectionAttempt getConnectionAttempt() {
		return connectionAttempt;
	}

	public static void markLoginQueryArrived() {
		loginQueryArrived.set(true);
	}

	public static boolean loginQueryArrived() {
		return loginQueryArrived.get();
	}

	public static void registerC2SPackets() {
		// Client registration lives in a dedicated holder class so that loading or verifying
		// ModPackets on a dedicated server can never eagerly resolve net.minecraft.client types:
		// the holder is only classloaded when this method actually runs on a client, and it is the
		// only server-reachable class allowed to reference client-only packet handlers.
		ClientPacketRegistration.register();
		registerS2CPackets();
	}

	private static class ClientPacketRegistration {
		static void register() {
			ClientLoginNetworking.registerGlobalReceiver(HANDSHAKE, HandshakeC2SPacket::receive);
			ClientLoginNetworking.registerGlobalReceiver(DATA, DataC2SPacket::receive);
		}
	}

	public static void registerS2CPackets() {
		ServerLoginNetworking.registerGlobalReceiver(HANDSHAKE, HandshakeS2CPacket::receive);
		ServerLoginNetworking.registerGlobalReceiver(DATA, DataS2CPacket::receive);
	}

	// Fires just after client go into login state and before any FML packet is sent.
	public static void onReady(ServerLoginPacketListenerImpl handler, MinecraftServer server, ServerLoginNetworking.LoginSynchronizer synchronizer,
			PacketSender sender) {
		synchronizer.waitFor(server.submit(() -> {
			// Player Exclude: an excluded player gets no HANDSHAKE query, so no DATA packet, no download secret, no sync,
			// no client-side version sync and no kick for a missing AutoModpack (the one intended exception to
			// require-modpack). The login continues as vanilla: whitelist, bans and registry sync still apply.
			if (playerExcluded(handler)) return;

			FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

			HandshakePacket handshakePacket = new HandshakePacket(ConfigUtils.advertisedLoaders(serverConfig), AM_VERSION, MC_VERSION);
			String jsonHandshakePacket = handshakePacket.toJson();

			buf.writeUtf(jsonHandshakePacket, Short.MAX_VALUE);
			sender.sendPacket(HANDSHAKE, buf);
		}));
	}

	// Player Exclude: the same profile and offline-UUID fallback HandshakeS2CPacket.processHandshake uses
	private static boolean playerExcluded(ServerLoginPacketListenerImpl handler) {
		GameProfile profile = ((ServerLoginNetworkHandlerAccessor) handler).getGameProfile();
		if (profile == null) return false;
		String playerName = GameHelpers.getPlayerName(profile);
		if (playerName == null) return false;
		UUID uuid = GameHelpers.getPlayerUUID(profile);
		if (uuid == null) uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + playerName).getBytes(StandardCharsets.UTF_8));
		if (!PlayerExcludeList.skipSync(uuid, playerName)) return false;
		// No modded/un-modded verdict for this login, so the in-game nag for un-modded clients is not sent either.
		Common.players.remove(playerName);
		return true;
	}
}
