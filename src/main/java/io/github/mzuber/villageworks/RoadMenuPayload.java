package io.github.mzuber.villageworks;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server-provided menu rows and actions; all commands are validated server-side. */
public record RoadMenuPayload(String mode,String title,String subtitle,List<Row> rows,List<Row> actions) implements CustomPacketPayload {
    public record Row(String label,String detail,String command,boolean highlighted) {}
    public static final Type<RoadMenuPayload> TYPE=new Type<>(Identifier.fromNamespaceAndPath("village_works","road_menu"));
    public static final StreamCodec<RegistryFriendlyByteBuf,RoadMenuPayload> CODEC=StreamCodec.of(
        (b,p)->{b.writeUtf(p.mode,16);b.writeUtf(p.title,80);b.writeUtf(p.subtitle,240);write(b,p.rows);write(b,p.actions);},
        b->new RoadMenuPayload(b.readUtf(16),b.readUtf(80),b.readUtf(240),read(b),read(b)));
    private static void write(RegistryFriendlyByteBuf b,List<Row> rows){
        b.writeVarInt(rows.size());
        for(var row:rows){b.writeUtf(row.label,160);b.writeUtf(row.detail,240);b.writeUtf(row.command,240);b.writeBoolean(row.highlighted);}
    }
    private static List<Row> read(RegistryFriendlyByteBuf b){
        int n=b.readVarInt();if(n<0||n>512)throw new IllegalArgumentException("Invalid road menu");
        var list=new ArrayList<Row>();for(int i=0;i<n;i++)list.add(new Row(b.readUtf(160),b.readUtf(240),b.readUtf(240),b.readBoolean()));return List.copyOf(list);
    }
    @Override public Type<RoadMenuPayload> type(){return TYPE;}
}
