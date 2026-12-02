package pl.aridlin.psychiatrykroles;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class RolesAdminScreen extends Screen {
    private RolesAdmin.Roster data;
    private UUID selected;
    private EditBox filter;
    private final Button[] rows = new Button[6];
    private final Button[] roles = new Button[4];
    private Button classToggle, prev, next;
    private int x, y, page;

    private RolesAdminScreen(RolesAdmin.Roster data) {
        super(Component.literal("Role i klasy"));
        this.data=data;
    }

    static void receive(RolesAdmin.Roster data) {
        var game=Minecraft.getInstance();
        if (game.screen instanceof RolesAdminScreen screen) {
            screen.data=data;
            screen.update();
        } else if (data.open()) game.setScreen(new RolesAdminScreen(data));
    }

    @Override protected void init() {
        x=(width-324)/2;
        y=(height-190)/2;
        String old=filter==null?"":filter.getValue();
        filter=addRenderableWidget(new EditBox(font,x+10,y+25,144,18,Component.literal("Szukaj gracza")));
        filter.setMaxLength(16);
        filter.setHint(Component.literal("Szukaj gracza"));
        filter.setValue(old);
        filter.setResponder(text->{page=0;update();});
        for (int i=0;i<rows.length;i++) {
            int row=i;
            rows[i]=addRenderableWidget(Button.builder(Component.empty(), button->{
                var visible=filtered();
                int index=page*rows.length+row;
                if (index<visible.size()) selected=visible.get(index).id();
                update();
            }).bounds(x+10,y+47+i*19,144,18).build());
        }
        prev=addRenderableWidget(Button.builder(Component.literal("‹"),button->{page--;update();})
            .bounds(x+10,y+163,26,18).build());
        next=addRenderableWidget(Button.builder(Component.literal("›"),button->{page++;update();})
            .bounds(x+128,y+163,26,18).build());
        addRenderableWidget(Button.builder(Component.literal("Odśwież"),button->send(new UUID(0,0),-1))
            .bounds(x+45,y+163,75,18).build());
        for (int i=0;i<roles.length;i++) {
            int role=i;
            roles[i]=addRenderableWidget(Button.builder(Component.literal(RolesAdmin.Role.values()[i].label),
                button->send(selected,role)).bounds(x+170+i%2*72,y+61+i/2*24,69,20).build());
        }
        classToggle=addRenderableWidget(Button.builder(Component.empty(),button->{
            var entry=selected();
            if(entry!=null) send(entry.id(),entry.wiesniuk()?4:5);
        }).bounds(x+170,y+128,141,20).build());
        update();
    }

    private List<RolesAdmin.Entry> filtered() {
        String search=filter.getValue().strip().toLowerCase(Locale.ROOT);
        return data.players().stream().filter(entry->entry.name().toLowerCase(Locale.ROOT).contains(search)).toList();
    }

    private RolesAdmin.Entry selected() {
        return data.players().stream().filter(entry->entry.id().equals(selected)).findFirst().orElse(null);
    }

    private void update() {
        var visible=filtered();
        page=Math.clamp(page,0,Math.max(0,(visible.size()-1)/rows.length));
        if (selected()==null && !visible.isEmpty()) selected=visible.get(page*rows.length).id();
        for (int i=0;i<rows.length;i++) {
            int index=page*rows.length+i;
            Button row=rows[i];
            row.visible=index<visible.size();
            if (row.visible) {
                var item=visible.get(index);
                row.setMessage(Component.literal(item.name()).withColor(item.id().equals(selected)?0xffc66d:0xffffff));
            }
        }
        prev.active=page>0;
        next.active=(page+1)*rows.length<visible.size();
        var entry=selected();
        for(int i=0;i<roles.length;i++) {
            final int choice=i;
            if(entry==null) {roles[i].active=false;continue;}
            boolean director=choice==3 || entry.role()==RolesAdmin.Role.ORDYNATOR;
            roles[i].active=entry.role().ordinal()!=choice && (!director ||
                data.operators() && minecraft.player!=null && !entry.id().equals(minecraft.player.getUUID()));
        }
        classToggle.active=entry!=null;
        classToggle.setMessage(Component.literal(entry!=null&&entry.wiesniuk()?"✓  Wieśniuk":"Wieśniuk"));
    }

    private void send(UUID target,int action) {
        if(target!=null) PacketDistributor.sendToServer(new RolesAdmin.Change(target,action));
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics,int mouseX,int mouseY,float delta) {
        graphics.fill(0,0,width,height,0x990c0e13);
    }
    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float delta) {
        renderBackground(graphics,mouseX,mouseY,delta);
        graphics.fill(x-1,y-1,x+325,y+191,0xff695b43);
        graphics.fill(x,y,x+324,y+190,0xff252832);
        graphics.fill(x+160,y+26,x+161,y+152,0xff4e515c);
        graphics.drawString(font,title,x+10,y+8,0xfff1d49a);
        var entry=selected();
        if(entry!=null) {
            graphics.drawString(font,entry.name(),x+170,y+28,0xfffcf4e3);
            graphics.drawString(font,"Rola   "+entry.role().label,x+170,y+43,0xffc1c6cd);
            graphics.drawString(font,"Klasa",x+170,y+114,0xffc1c6cd);
        }
        graphics.drawString(font,data.result(),x+170,y+160,0xffa4dbc1);
        for (var widget:renderables) widget.render(graphics,mouseX,mouseY,delta);
    }
}
