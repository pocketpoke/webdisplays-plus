package com.cinemamod.webdisplays;

import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import static com.mojang.blaze3d.platform.InputConstants.*;
import static org.lwjgl.sdl.SDLScancode.*;

final class GripScreen extends Screen {
    private static final int W = 132, H = 190, TRACK = 53, ROW = 17, BUTTON = 41;
    private static final int MINT = 0xff52ffbd, MUTED = 0xffb2c2d3;
    private static final Grip.Setting[] SETTINGS = Grip.Setting.values();
    private final Grip grip;
    private final float[] original;
    private final String[] labels = new String[SETTINGS.length];
    private int left, top, selected, drag = -1;
    private double grabX, grabY;
    private boolean saved, error, positioned, preview;
    private float health;

    GripScreen(Grip grip) {
        super(Component.literal("minePad grip"));
        this.grip = grip;
        original = grip.values.clone();
        for (int i=0; i<SETTINGS.length; i++) update(i, original[i]);
    }

    @Override protected void init() {
        if (!positioned) {
            left = grip == Grip.LEFT ? width-W-4 : 4;
            top = grip == Grip.LEFT ? 35 : 6;
            positioned = true;
        }
        move(left, top);
        if (minecraft.player != null) health = minecraft.player.getHealth();
    }

    private void move(double x, double y) {
        left = Math.clamp((int)x, 0, Math.max(0, width-W));
        top = Math.clamp((int)y, 0, Math.max(0, height-H));
    }

    private void update(int i, float value) {
        float n = grip.clamp(SETTINGS[i], value);
        grip.values[i] = n;
        labels[i] = String.format(Locale.ROOT,"%.1f",n) + (i == 6 ? "%" : i >= 3 ? "°" : "");
    }

    private void save() {
        if (!Grip.save()) { error = true; return; }
        saved = true;
        onClose();
    }

    @Override public void removed() {
        if (!saved) System.arraycopy(original, 0, grip.values, 0, original.length);
    }

    @Override public void tick() {
        var p = minecraft.player;
        if (p == null || Grip.held(p) != grip || p.getHealth() < health) { onClose(); return; }
        health = p.getHealth();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g, int x, int y, float tick) {}

    private int row(double x, double y) {
        int i = (int)Math.floor((y-top-27)/ROW);
        return x >= left && x < left+W && i >= 0 && i < SETTINGS.length ? i : -1;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int x, int y, float tick) {
        if (preview) return;
        int l=left, t=top;
        g.fill(l+2,t+2,l+W+2,t+H+2,0x55000000);
        g.fill(l,t,l+W,t+H,0xee101720);
        g.fill(l,t,l+W,t+24,0xff223141);
        g.fill(l,t,l+2,t+24,MINT);
        g.text(font,"Grip",l+7,t+8,MINT,false);
        g.text(font,grip.label,l+42,t+8,-1,false);
        g.text(font,"= =",l+W-22,t+8,MUTED,false);
        for (int i=0; i<SETTINGS.length; i++) {
            var s=SETTINGS[i];
            int cy=t+27+ROW*i+8, start=l+37;
            boolean hover = row(x,y)==i;
            if (hover || i==selected) g.fill(l+3,cy-7,l+W-3,cy+8,0xff243342);
            int accent = hover || i==selected ? MINT : 0xff9ebbd1;
            g.text(font,s.label,l+7,cy-4,accent,false);
            int knob=start+Math.round((grip.values[i]-s.min)*TRACK/(s.max-s.min));
            int center=start+Math.round((grip.initial(s)-s.min)*TRACK/(s.max-s.min));
            g.fill(start,cy-1,start+TRACK,cy+1,0xff526579);
            g.fill(center,cy-3,center+1,cy+3,MUTED);
            if (knob!=center) g.fill(Math.min(knob,center),cy-1,Math.max(knob,center),cy+1,accent);
            g.fill(knob-1,cy-4,knob+2,cy+4,accent);
            g.text(font,labels[i],l+W-6-font.width(labels[i]),cy-4,-1,false);
        }
        g.centeredText(font,error ? "Save failed" : "Shift fine · Space hide",l+W/2,t+149,error?0xffff9988:MUTED);
        for (int i=0; i<3; i++) {
            int bx=l+5+i*BUTTON;
            boolean hover=x>=bx && x<bx+BUTTON-2 && y>=t+165 && y<t+185;
            g.fill(bx,t+165,bx+BUTTON-2,t+185,i==2 ? (hover?0xff8affd5:MINT) : (hover?0xff40546a:0xff273644));
            g.centeredText(font,i==0?"Reset":i==1?"Cancel":"Save",bx+(BUTTON-2)/2,t+171,i==2?0xff101720:-1);
        }
    }

    private void slide(double x) {
        var s=SETTINGS[selected];
        update(selected,(float)(s.min+(x-left-37)*(s.max-s.min)/TRACK));
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        double x=e.x()-left, y=e.y()-top;
        int i=row(e.x(),e.y());
        if (preview && e.button()==MOUSE_BUTTON_LEFT) { drag=-3; return true; }
        if (i>=0 && e.button()==MOUSE_BUTTON_RIGHT) { update(i, grip.initial(SETTINGS[i])); return true; }
        if (e.button()!=MOUSE_BUTTON_LEFT) return true;
        if (x<0 || x>=W || y<0 || y>=H) drag=-3;
        else if (y<24) { drag=-2; grabX=x; grabY=y; }
        else if (i>=0) {
            selected=i;
            if (x>=34 && x<=40+TRACK) { drag=i; slide(e.x()); }
        } else if (y>=165 && y<185 && x>=5 && x<W-5 && (x-5)%BUTTON<BUTTON-2) {
            switch ((int)(x-5)/BUTTON) {
                case 0 -> { for (int j=0;j<SETTINGS.length;j++) update(j,grip.initial(SETTINGS[j])); }
                case 1 -> onClose();
                case 2 -> save();
            }
        }
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (drag==-2) move(e.x()-grabX,e.y()-grabY);
        else if (drag==-3 && minecraft.player!=null) minecraft.player.turn(dx*2,dy*2);
        else if (drag>=0) slide(e.x());
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent e) { drag=-1; return true; }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (preview) return true;
        int i=row(x,y);
        if (i>=0 && dy!=0) {
            selected=i;
            update(i,grip.values[i]+Math.copySign(minecraft.hasShiftDown()?.1f:1f,(float)dy));
        }
        return true;
    }

    @Override public boolean keyReleased(KeyEvent e) {
        if (e.key()!=SDL_SCANCODE_SPACE) return super.keyReleased(e);
        preview=false;
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        switch(e.key()) {
            case SDL_SCANCODE_SPACE -> preview=true;
            case SDL_SCANCODE_UP -> selected=Math.floorMod(selected-1,SETTINGS.length);
            case SDL_SCANCODE_DOWN -> selected=(selected+1)%SETTINGS.length;
            case SDL_SCANCODE_LEFT, SDL_SCANCODE_RIGHT -> update(selected,grip.values[selected]+
                    (e.hasShiftDown()?.1f:1f)*(e.key()==SDL_SCANCODE_LEFT?-1:1));
            case SDL_SCANCODE_RETURN, SDL_SCANCODE_KP_ENTER -> save();
            default -> { return super.keyPressed(e); }
        }
        return true;
    }
}
