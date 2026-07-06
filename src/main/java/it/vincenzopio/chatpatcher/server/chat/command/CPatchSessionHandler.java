package it.vincenzopio.chatpatcher.server.chat.command;

import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.proxy.VelocityServer;
import com.velocitypowered.proxy.connection.client.ConnectedPlayer;
import com.velocitypowered.proxy.protocol.packet.chat.CommandHandler;
import com.velocitypowered.proxy.protocol.packet.chat.builder.ChatBuilderV2;
import com.velocitypowered.proxy.protocol.packet.chat.session.SessionPlayerCommandPacket;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;

public final class CPatchSessionHandler implements CommandHandler<SessionPlayerCommandPacket> {

    private static final Logger LOGGER = LogManager.getLogger(CommandHandler.class);

    private static final boolean IS_CTD;
    private static final Method STANDARD_METHOD;

    static {
        boolean ctd = false;
        Method std = null;
        try {
            CommandHandler.class.getDeclaredMethod("queueCommandResult",
                Logger.class, VelocityServer.class, ConnectedPlayer.class, BiFunction.class,
                String.class, Instant.class, com.velocitypowered.proxy.protocol.packet.chat.LastSeenMessages.class,
                CommandExecuteEvent.InvocationInfo.class);
            ctd = true;
        } catch (NoSuchMethodException e) {
            try {
                std = CommandHandler.class.getDeclaredMethod("queueCommandResult",
                    VelocityServer.class, ConnectedPlayer.class, BiFunction.class,
                    String.class, Instant.class, com.velocitypowered.proxy.protocol.packet.chat.LastSeenMessages.class,
                    CommandExecuteEvent.InvocationInfo.class);
            } catch (NoSuchMethodException ex) {
                throw new ExceptionInInitializerError("Cannot find queueCommandResult on this Velocity version");
            }
        }
        IS_CTD = ctd;
        STANDARD_METHOD = std;
    }

    private final ConnectedPlayer player;
    private final VelocityServer server;

    public CPatchSessionHandler(ConnectedPlayer player, VelocityServer server) {
        this.player = player;
        this.server = server;
    }

    @Override
    public Class<SessionPlayerCommandPacket> packetClass() {
        return SessionPlayerCommandPacket.class;
    }

    @Override
    public void handlePlayerCommandInternal(SessionPlayerCommandPacket packet) {
        BiFunction<CommandExecuteEvent, com.velocitypowered.proxy.protocol.packet.chat.LastSeenMessages, CompletableFuture<com.velocitypowered.proxy.protocol.MinecraftPacket>> creator =
            (event, item) -> {
                CommandExecuteEvent.CommandResult result = event.getResult();
                if (result == CommandExecuteEvent.CommandResult.denied()) {
                    return CompletableFuture.completedFuture(null);
                }
                String commandToRun = result.getCommand().orElse(packet.getCommand());
                if (result.isForwardToServer()) {
                    ChatBuilderV2 write = this.player.getChatBuilderFactory()
                            .builder().setTimestamp(packet.getTimeStamp())
                            .asPlayer(this.player).message("/" + commandToRun);
                    return CompletableFuture.completedFuture(write.toServer());
                }
                return runCommand(this.server, this.player, commandToRun, hasRun -> {
                    if (hasRun) return null;
                    return this.player.getChatBuilderFactory()
                            .builder().setTimestamp(packet.getTimeStamp())
                            .asPlayer(this.player).message("/" + commandToRun).toServer();
                });
            };

        if (IS_CTD) {
            queueCommandResult(LOGGER, this.server, this.player, creator,
                packet.getCommand(), packet.getTimeStamp(), null,
                new CommandExecuteEvent.InvocationInfo(CommandExecuteEvent.SignedState.UNSIGNED, CommandExecuteEvent.Source.PLAYER));
        } else {
            try {
                STANDARD_METHOD.invoke(this, this.server, this.player, creator,
                    packet.getCommand(), packet.getTimeStamp(), null,
                    new CommandExecuteEvent.InvocationInfo(CommandExecuteEvent.SignedState.UNSIGNED, CommandExecuteEvent.Source.PLAYER));
            } catch (Exception e) {
                throw new RuntimeException("Failed to invoke queueCommandResult", e);
            }
        }
    }
}
