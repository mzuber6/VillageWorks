package io.github.mzuber.villageworks;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record PlanningPayload(String road,String style,String grading,boolean lighting,boolean slabs,boolean walls,boolean treeClearing,boolean ready,boolean preview,
                              List<String> overview,List<String> materials,List<String> issues) implements CustomPacketPayload {
    public static final Type<PlanningPayload> TYPE=new Type<>(Identifier.fromNamespaceAndPath("village_works","planning"));
    public static final StreamCodec<RegistryFriendlyByteBuf,PlanningPayload> CODEC=StreamCodec.of(
        (b,p)->{b.writeUtf(p.road,80);b.writeUtf(p.style,32);b.writeUtf(p.grading,32);b.writeBoolean(p.lighting);b.writeBoolean(p.slabs);b.writeBoolean(p.walls);b.writeBoolean(p.treeClearing);b.writeBoolean(p.ready);b.writeBoolean(p.preview);
            write(b,p.overview);write(b,p.materials);write(b,p.issues);},
        b->new PlanningPayload(b.readUtf(80),b.readUtf(32),b.readUtf(32),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),read(b),read(b),read(b)));
    private static void write(RegistryFriendlyByteBuf b,List<String> data){
        b.writeVarInt(data.size());for(String s:data)b.writeUtf(s,240);
    }
    private static List<String> read(RegistryFriendlyByteBuf b){
        int n=b.readVarInt();if(n<0||n>32)throw new IllegalArgumentException("Invalid planning section");
        var rows=new ArrayList<String>();for(int i=0;i<n;i++)rows.add(b.readUtf(240));return List.copyOf(rows);
    }
    @Override public Type<PlanningPayload> type(){return TYPE;}
}
