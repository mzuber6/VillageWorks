package io.github.mzuber.villageworks;

import java.util.*;
import io.github.mzuber.villageworks.core.ProjectRegistry;
import io.github.mzuber.villageworks.road.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

/** Packet-only labels: never spawn persistent entities or change the world. */
final class MarkerLabels {
    private record Label(int entityId,String text) {}
    private record Viewer(ServerPlayer player,String dimension,Map<RoadMarker,Label> labels) {}
    private final Map<UUID,Viewer> viewers=new HashMap<>();
    private record Hover(ServerPlayer player,RoadMarker marker,Label label){}
    private final Map<UUID,Hover> hovering=new HashMap<>();
    private Map<RoadMarker,String> chests=Map.of();
    void updateHover(MinecraftServer server){
        hovering.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        for(var p:server.getPlayerList().getPlayers()){
            RoadMarker wanted=null;String text=null;
            if(!chests.isEmpty()&&p.pick(8,1,false) instanceof net.minecraft.world.phys.BlockHitResult hit&&hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK){
                var pos=hit.getBlockPos();var key=new RoadMarker(p.level().dimension().identifier().toString(),pos.getX(),pos.getY(),pos.getZ());
                if(chests.containsKey(key)&&p.level().hasChunkAt(pos)&&p.level().getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.ChestBlock){
                    wanted=key;text=chests.get(key);
                }
            }
            var old=hovering.get(p.getUUID());
            if(old!=null&&(old.player!=p||!old.marker.equals(wanted)||!old.label.text.equals(text))){
                remove(p,List.of(old.label));hovering.remove(p.getUUID());old=null;
            }
            if(old==null&&wanted!=null)hovering.put(p.getUUID(),new Hover(p,wanted,spawn(p,wanted,text)));
        }
    }
    void update(MinecraftServer server,ProjectRegistry registry,Map<RoadMarker,String> campLabels) {
        var chestMap=new HashMap<RoadMarker,String>();
        for(var entry:campLabels.entrySet())if(entry.getValue().equals("Supply chest")||entry.getValue().equals("Recovered materials chest"))chestMap.put(entry.getKey(),entry.getValue());
        chests=Map.copyOf(chestMap);
        viewers.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        for(var p:server.getPlayerList().getPlayers()) {
            String dim=p.level().dimension().identifier().toString();
            var viewer=viewers.get(p.getUUID());
            if(viewer==null||viewer.player!=p||!viewer.dimension.equals(dim)) {
                if(viewer!=null) remove(p,viewer.labels.values());
                viewer=new Viewer(p,dim,new HashMap<>());viewers.put(p.getUUID(),viewer);
            }
            Map<RoadMarker,String> wanted=new HashMap<>();
            for(var project:registry.all()) if(project instanceof RoadProject road) {
                var markers=road.markers();
                for(int i=0;i<markers.size();i++) {
                    var m=markers.get(i);
                    if(!m.dimension().equals(dim)||p.distanceToSqr(m.x()+.5,m.y()+.5,m.z()+.5)>32*32)continue;
                    var pos=new BlockPos(m.x(),m.y(),m.z());
                    if(p.level().hasChunkAt(pos)&&p.level().getBlockState(pos).getBlock() instanceof LightningRodBlock)
                        wanted.putIfAbsent(m,road.name()+" - "+(i+1));
                }
            }
            for(var entry:campLabels.entrySet()){
                var m=entry.getKey();var pos=new BlockPos(m.x(),m.y(),m.z());
                if(m.dimension().equals(dim)&&p.distanceToSqr(m.x()+.5,m.y()+.5,m.z()+.5)<=32*32&&p.level().hasChunkAt(pos)&&
                    p.level().getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.CampfireBlock)
                    wanted.put(m,entry.getValue());
            }
            var current=viewer.labels;
            for(var m:List.copyOf(current.keySet())) {
                var label=current.get(m);
                if(!Objects.equals(wanted.get(m),label.text)) {
                    remove(p,List.of(label));current.remove(m);
                }
            }
            for(var entry:wanted.entrySet()) if(!current.containsKey(entry.getKey()))
                current.put(entry.getKey(),spawn(p,entry.getKey(),entry.getValue()));
        }
    }
    private static Label spawn(ServerPlayer p,RoadMarker marker,String text) {
        var display=new Display.TextDisplay(EntityTypes.TEXT_DISPLAY,p.level());
        var tag=new CompoundTag();
        tag.put("text",ComponentSerialization.CODEC.encodeStart(NbtOps.INSTANCE,Component.literal(text)).getOrThrow());
        tag.putString("billboard","center");
        display.load(TagValueInput.create(ProblemReporter.DISCARDING,p.level().registryAccess(),tag));
        display.setPos(marker.x()+.5,marker.y()+1.15,marker.z()+.5);
        p.connection.send(new ClientboundAddEntityPacket(display.getId(),display.getUUID(),
            display.getX(),display.getY(),display.getZ(),0,0,EntityTypes.TEXT_DISPLAY,0,Vec3.ZERO,0));
        var data=display.getEntityData().getNonDefaultValues();
        if(data!=null&&!data.isEmpty())p.connection.send(new ClientboundSetEntityDataPacket(display.getId(),data));
        return new Label(display.getId(),text);
    }
    private static void remove(ServerPlayer p,Collection<Label> labels) {
        if(!labels.isEmpty())p.connection.send(new ClientboundRemoveEntitiesPacket(labels.stream().mapToInt(Label::entityId).toArray()));
    }
    void clear(MinecraftServer server) {
        for(var p:server.getPlayerList().getPlayers()) {
            var viewer=viewers.get(p.getUUID());if(viewer!=null)remove(p,viewer.labels.values());
        }
        for(var p:server.getPlayerList().getPlayers()){var h=hovering.get(p.getUUID());if(h!=null)remove(p,List.of(h.label));}
        viewers.clear();hovering.clear();chests=Map.of();
    }
}
