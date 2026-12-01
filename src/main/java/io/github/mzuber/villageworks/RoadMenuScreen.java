package io.github.mzuber.villageworks;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class RoadMenuScreen extends Screen {
    private static final int WHITE=0xFFF2F5F3,MUTED=0xFFABB8B4,ACCENT=0xFF8CDBA9,PANEL=0xF51C2528,CARD=0xFF283437;
    private final RoadMenuPayload data;
    private int scroll;
    private EditBox input;
    RoadMenuScreen(RoadMenuPayload data){super(Component.literal(data.title()));this.data=data;}
    RoadMenuScreen preservePaletteScroll(RoadMenuPayload next){
        var screen=new RoadMenuScreen(next);
        if(data.mode().equals("palette")&&next.mode().equals("palette")&&data.title().equals(next.title()))
            screen.scroll=scroll;
        return screen;
    }
    private int left(){return Math.max(8,width/2-220);}
    private int right(){return Math.min(width-8,width/2+220);}
    private int bottom(){return height-8;}
    private int rowsTop(){return data.mode().equals("register")?100:62;}
    private int actionStep(){return height<220?17:23;}
    private int rowsBottom(){return bottom()-10-((data.actions().size()+1)/2)*actionStep();}
    private int visible(){return Math.max(1,(rowsBottom()-rowsTop())/29);}
    private void command(String cmd){
        if(minecraft!=null&&minecraft.player!=null){
            minecraft.player.connection.sendCommand(cmd);
            if(cmd.equals("vw preview"))onClose();
        }
    }
    @Override protected void init(){
        scroll=Math.min(scroll,Math.max(0,data.rows().size()-visible()));
        int l=left()+10,r=right()-10,w=(r-l-6)/2;
        if(data.mode().equals("register")){
            input=addRenderableWidget(new EditBox(font,l,63,r-l-100,20,Component.literal("Road name")));
            input.setMaxLength(80);
            addRenderableWidget(Button.builder(Component.literal("Create road"),b->{
                String name=input.getValue().strip();if(!name.isEmpty())command("vw create "+name);
            }).bounds(r-94,63,94,20).build());
        }
        int start=bottom()-8-((data.actions().size()+1)/2)*actionStep();
        for(int i=0;i<data.actions().size();i++){
            var a=data.actions().get(i);int x=l+(i%2)*(w+6),y=start+(i/2)*actionStep();
            addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(a.label(),w-8)),b->command(a.command()))
                .bounds(x,y,w,actionStep()-3).build());
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float d){
        int l=left(),r=right(),b=bottom();
        g.fill(l,8,r,b,PANEL);g.fill(l,8,r,11,ACCENT);
        g.text(font,"VILLAGE WORKS  /  "+data.mode().toUpperCase(Locale.ROOT),l+10,17,ACCENT);
        g.text(font,font.plainSubstrByWidth(data.title(),r-l-20),l+10,30,WHITE);
        g.text(font,font.plainSubstrByWidth(data.subtitle(),r-l-20),l+10,45,MUTED);
        if(data.mode().equals("register"))g.text(font,"CREATE A NEW ROAD OR SELECT AN EXISTING ONE",l+10,88,ACCENT);
        g.enableScissor(l+10,rowsTop(),r-10,rowsBottom());
        for(int i=scroll;i<Math.min(data.rows().size(),scroll+visible());i++){
            var row=data.rows().get(i);int y=rowsTop()+(i-scroll)*29;
            boolean hover=mx>=l+10&&mx<r-10&&my>=y&&my<y+26;
            g.fill(l+10,y,r-10,y+26,row.highlighted()?0xFF355A46:hover&&!row.command().isEmpty()?0xFF36484B:CARD);
            g.text(font,font.plainSubstrByWidth(row.label(),r-l-34),l+17,y+3,WHITE);
            g.text(font,font.plainSubstrByWidth(row.detail(),r-l-34),l+17,y+15,MUTED);
        }
        g.disableScissor();
        if(data.rows().isEmpty()&&!data.mode().equals("register"))g.text(font,"No roads or waypoints to show.",l+17,rowsTop()+6,MUTED);
        if(data.rows().size()>visible()){
            int rowHeight=Math.max(1,rowsBottom()-rowsTop());
            int thumb=Math.max(8,rowHeight*visible()/data.rows().size());
            int dy=(rowHeight-thumb)*scroll/Math.max(1,data.rows().size()-visible());
            g.fill(r-6,rowsTop(),r-3,rowsBottom(),CARD);
            g.fill(r-6,rowsTop()+dy,r-3,rowsTop()+dy+thumb,ACCENT);
        }
        super.extractRenderState(g,mx,my,d);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean doubleClick){
        if(e.button()==0&&e.x()>=left()+10&&e.x()<right()-10&&e.y()>=rowsTop()&&e.y()<rowsBottom()){
            int index=scroll+(int)((e.y()-rowsTop())/29);
            if(index<data.rows().size()&&index<scroll+visible()){
                var cmd=data.rows().get(index).command();if(!cmd.isEmpty()){command(cmd);return true;}
            }
        }
        return super.mouseClicked(e,doubleClick);
    }
    @Override public boolean mouseScrolled(double x,double y,double h,double v){
        scroll=Math.max(0,Math.min(Math.max(0,data.rows().size()-visible()),scroll-(int)Math.signum(v)));return true;
    }
    @Override public boolean isPauseScreen(){return false;}
}
