package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.road.*;
import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Dedicated planning workspace, with an uncluttered design tab and a separate estimate. */
final class PlanningScreen extends Screen {
    private static final int WHITE=0xFFF2F5F3,MUTED=0xFFABB8B4,ACCENT=0xFF8CDBA9,PANEL=0xF51C2528,CARD=0xFF283437;
    private final PlanningPayload data;
    private int tab;
    private int scroll;
    PlanningScreen(PlanningPayload data,int tab){
        super(Component.literal("Construction planning"));this.data=data;this.tab=tab;
    }
    int tab(){return tab;}
    private int left(){return Math.max(8,width/2-220);}
    private int right(){return Math.min(width-8,width/2+220);}
    private int mid(){return (left()+right())/2;}
    private int top(){return 8;}
    private int bottom(){return height-8;}
    private int contentTop(){return top()+67;}
    private int contentBottom(){return bottom()-32;}
    private void button(String name,int x,int y,int w,int h,Runnable run,boolean active){
        var b=addRenderableWidget(Button.builder(Component.literal(name),v->run.run()).bounds(x,y,w,h).build());b.active=active;
    }
    @Override protected void init(){
        int l=left()+10,r=right()-10,half=(r-l-8)/2;
        int third=(r-l-8)/3;
        button("Design",l,top()+37,third,20,()->switchTab(0),tab!=0);
        button("Features",l+third+4,top()+37,third,20,()->switchTab(1),tab!=1);
        button("Estimate",l+2*(third+4),top()+37,third,20,()->switchTab(2),tab!=2);
        if(tab==0){
            int step=Math.max(12,Math.min(22,(contentBottom()-contentTop()-13)/4));
            int y=contentTop()+13;
            for(var style:RoadStyle.values()){
                String label=(style.name().equals(data.style())?"✓ ":"")+style.label+" "+style.minWidth+"–"+style.maxWidth;
                button(label,l,y,half,step-2,()->command("vw style "+style.name()),!style.name().equals(data.style()));y+=step;
            }
            y=contentTop()+13;
            for(var grade:GradingMode.values()){
                String label=(grade.name().equals(data.grading())?"✓ ":"")+grade.label;
                button(label,l+half+8,y,half,step-2,()->command("vw grading "+grade.name()),!grade.name().equals(data.grading()));y+=step;
            }
            button("Lights: "+(data.lighting()?"ON":"OFF"),l+half+8,y,half,step-2,()->command("vw lighting "+!data.lighting()),true);
        }else if(tab==1){
            int y=contentTop()+13,step=Math.max(16,Math.min(24,(contentBottom()-y)/4));
            button("Lights: "+(data.lighting()?"ON":"OFF"),l,y,r-l,step-2,()->command("vw lighting "+!data.lighting()),true);
            button("Slab transitions: "+(data.slabs()?"ON":"OFF"),l,y+step,r-l,step-2,()->command("vw slabs "+!data.slabs()),true);
            button("Propose tree clearing: "+(data.treeClearing()?"ON":"OFF"),l,y+3*step,r-l,step-2,()->command("vw trees "+!data.treeClearing()),true);
            button("Retaining walls: "+(data.walls()?"ON":"OFF"),l,y+2*step,r-l,step-2,()->command("vw walls "+!data.walls()),true);
        }
        int quarter=(r-l-12)/4;
        button("Back",l,bottom()-25,quarter,20,()->command("vw details"),true);
        button("Refresh",l+quarter+4,bottom()-25,quarter,20,()->command("vw estimate"),data.ready());
        button(data.preview()?"Hide preview":"Preview",l+2*(quarter+4),bottom()-25,quarter,20,()->{command("vw preview");onClose();},data.ready());
        button("Construct",l+3*(quarter+4),bottom()-25,quarter,20,()->command("vw construction"),data.ready());
    }
    private void switchTab(int next){
        if(minecraft!=null)minecraft.setScreenAndShow(new PlanningScreen(data,next));
    }
    private void command(String command){if(minecraft!=null&&minecraft.player!=null)minecraft.player.connection.sendCommand(command);}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float d){
        int l=left(),r=right(),m=mid(),t=top(),b=bottom(),ct=contentTop(),cb=contentBottom();
        g.fill(l,t,r,b,PANEL);g.fill(l,t,r,t+3,ACCENT);
        g.text(font,"VILLAGE WORKS  /  PLANNING",l+10,t+9,ACCENT);
        g.text(font,font.plainSubstrByWidth(data.road(),r-l-20),l+10,t+22,WHITE);
        if(tab==0){
            g.text(font,"ROAD STYLE",l+10,ct,ACCENT);
            g.text(font,"TERRAIN GRADING",m+4,ct,ACCENT);
            int desc=ct+106;
            if(desc+30<cb){
                g.fill(l+10,desc,r-10,cb-3,CARD);
                String style=switch(RoadStyle.valueOf(data.style())){
                    case FOOTPATH->"Narrow, mostly dirt path with coarse dirt edges.";
                    case COUNTRY_TRAIL->"Dirt paths with packed mud and rough edges.";
                    case COUNTRY_ROAD->"Wider dirt path, packed mud and mud-brick edges.";
                    case TOWN_ROAD->"Stone and packed mud, with a mud-brick border.";
                };
                String grade=switch(GradingMode.valueOf(data.grading())){
                    case MINIMAL->"Follows the existing ground. No cut or fill.";
                    case MODERATE->"Smooths small bumps and dips; up to one block of grading.";
                    case EXTENSIVE->"Smooths hills and dips without a fixed grading depth limit.";
                };
                g.text(font,font.plainSubstrByWidth(style,r-l-32),l+16,desc+7,WHITE);
                g.text(font,font.plainSubstrByWidth(grade,r-l-32),l+16,desc+20,MUTED);
            }
        }else if(tab==1){
            g.text(font,"OPTIONAL ROAD FEATURES",l+10,ct,ACCENT);
        }else{
            g.fill(l+10,ct,r-10,cb,CARD);
            g.enableScissor(l+12,ct+2,r-12,cb-2);
            int y=ct+8-scroll;
            y=section(g,"ESTIMATE",data.overview(),l+18,r-18,y);
            y=section(g,"REQUIRED MATERIALS",data.materials(),l+18,r-18,y);
            y=section(g,"SITE NOTES",data.issues(),l+18,r-18,y);
            g.disableScissor();
            if(totalHeight()>cb-ct)g.text(font,"Scroll for more",r-92,cb-11,MUTED);
        }
        super.extractRenderState(g,mx,my,d);
    }
    private int section(GuiGraphicsExtractor g,String heading,List<String> rows,int l,int r,int y){
        g.text(font,heading,l,y,ACCENT);y+=15;
        if(rows.isEmpty()){g.text(font,"—",l,y,MUTED);y+=13;}
        else for(String row:rows){
            int colon=row.indexOf(':');
            if(colon>0&&row.length()-colon<27){
                String label=row.substring(0,colon),value=row.substring(colon+1).trim();
                g.text(font,font.plainSubstrByWidth(label,r-l-font.width(value)-8),l,y,MUTED);
                g.text(font,value,r-font.width(value),y,WHITE);
            }else g.text(font,font.plainSubstrByWidth(row,r-l),l,y,WHITE);
            y+=13;
        }
        return y+12;
    }
    private int totalHeight(){return 8+3*27+13*(Math.max(1,data.overview().size())+Math.max(1,data.materials().size())+Math.max(1,data.issues().size()));}
    @Override public boolean mouseScrolled(double x,double y,double h,double v){
        if(tab!=2)return false;
        scroll=Math.max(0,Math.min(Math.max(0,totalHeight()-(contentBottom()-contentTop())),scroll-(int)(v*26)));return true;
    }
    @Override public boolean isPauseScreen(){return false;}
}
