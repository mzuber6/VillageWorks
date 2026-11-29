package io.github.mzuber.villageworks;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record WaypointPayload(UUID token, String name, List<String> rows, int clicked) implements CustomPacketPayload {
    public static final Type<WaypointPayload> TYPE=new Type<>(Identifier.fromNamespaceAndPath("village_works","waypoints"));
    public static final StreamCodec<RegistryFriendlyByteBuf,WaypointPayload> CODEC=StreamCodec.of(
        (buf,p)->{buf.writeUUID(p.token);buf.writeUtf(p.name,80);buf.writeVarInt(p.rows.size());
            for(String row:p.rows)buf.writeUtf(row,100);buf.writeVarInt(p.clicked);},
        buf->{var token=buf.readUUID();String name=buf.readUtf(80);int n=buf.readVarInt();
            if(n<0||n>256)throw new IllegalArgumentException("Invalid marker count");
            var rows=new ArrayList<String>();for(int i=0;i<n;i++) rows.add(buf.readUtf(100));
            return new WaypointPayload(token,name,List.copyOf(rows),buf.readVarInt());});
    @Override public Type<WaypointPayload> type(){return TYPE;}
}
