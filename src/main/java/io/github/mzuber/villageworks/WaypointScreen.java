package io.github.mzuber.villageworks;

import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class WaypointScreen extends Screen {
    private final WaypointPayload data;
    private final List<Integer> order=new ArrayList<>();
    private int scroll, dragging=-1;
    WaypointScreen(WaypointPayload data) {
        super(Component.literal(data.name()+" — Waypoints"));
        this.data=data;
        for(int i=0;i<data.rows().size();i++)order.add(i);
    }
    private int left(){return Math.max(12,width/2-150);}
    private int right(){return Math.min(width-12,width/2+150);}
    private int top(){return 58;}
    private int visible(){return Math.max(1,(height-108)/24);}
    private void clamp(){scroll=Math.max(0,Math.min(scroll,Math.max(0,order.size()-visible())));}
    @Override protected void init(){
        clamp();
        addRenderableWidget(Button.builder(Component.literal("Save order"),b->save()).bounds(width/2-105,height-32,100,20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"),b->onClose()).bounds(width/2+5,height-32,100,20).build());
    }
    private void save(){
        if(minecraft==null||minecraft.player==null)return;
        String csv=order.stream().map(i->Integer.toString(i+1)).collect(Collectors.joining(","));
        minecraft.player.connection.sendCommand("vw applyorder "+data.token()+" "+csv);
        onClose();
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta){
        super.extractRenderState(g,mx,my,delta);
        g.centeredText(font,title,width/2,12,0xFFFFFFFF);
        g.centeredText(font,"Drag rows to change their order. Save to apply.",width/2,32,0xFFCCCCCC);
        for(int i=scroll;i<Math.min(order.size(),scroll+visible());i++){
            int y=top()+(i-scroll)*24, original=order.get(i);
            g.fill(left(),y,right(),y+22,dragging==i?0xFF586A7B: original==data.clicked()?0xFF3A644B:0xFF30343B);
            String text="≡  "+(i+1)+". "+data.rows().get(original)+(original==data.clicked()?" [clicked]":"");
            g.text(font,font.plainSubstrByWidth(text,right()-left()-12),left()+6,y+7,0xFFFFFFFF);
        }
    }
    private int row(double y){return scroll+(int)Math.floor((y-top())/24);}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean doubleClick){
        int i=row(e.y());
        if(e.button()==0&&e.x()>=left()&&e.x()<right()&&e.y()>=top()&&i>=scroll&&i<Math.min(order.size(),scroll+visible())){
            dragging=i;return true;
        }
        return super.mouseClicked(e,doubleClick);
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
        if(dragging<0)return super.mouseDragged(e,dx,dy);
        if(e.y()<top()&&scroll>0)scroll--;
        if(e.y()>top()+visible()*24&&scroll+visible()<order.size())scroll++;
        int target=Math.max(0,Math.min(order.size()-1,row(e.y())));
        if(target!=dragging){order.add(target,order.remove(dragging));dragging=target;}
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e){
        if(dragging>=0){dragging=-1;return true;}
        return super.mouseReleased(e);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        scroll-=(int)Math.signum(vertical);clamp();return true;
    }
    @Override public boolean isPauseScreen(){return false;}
}
