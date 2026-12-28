package com.cinemamod.webdisplays;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import static com.mojang.blaze3d.platform.InputConstants.*;

final class BravePage {
    private final BraveRuntime runtime;
    private final int width, height;
    private final AtomicReference<byte[]> frame = new AtomicReference<>();
    private volatile String session, target, url;
    private volatile boolean closed, paused, ready, failed;
    private volatile int back = -1, forward = -1;
    private DynamicTexture texture;
    private int buttons;
    private int clickCount;
    private int lastScan = -1, lastVk, lastLocation, lastMods;
    private String lastKey = "Unidentified", lastCode = "";
    private final Set<Integer> held = new HashSet<>();
    private boolean charSent;

    BravePage(BraveRuntime runtime, String url, int width, int height) {
        this.runtime = runtime;
        this.width = width;
        this.height = height;
        this.url = url;
        runtime.send(null,"Target.createTarget",Map.of("url","about:blank","newWindow",true,
                "width",width,"height",height), result -> {
            if (result == null) { failed=true; return; }
            target=result.get("targetId").getAsString();
            if (closed) { destroy(); return; }
            runtime.send(null,"Target.attachToTarget",Map.of("targetId",target,"flatten",true), attached -> {
                if (closed) return;
                if (attached == null) { failed=true; destroy(); return; }
                session=attached.get("sessionId").getAsString();
                runtime.pages.put(session,this);
                if (closed) { destroy(); return; }
                command("Page.enable",Map.of());
                command("Emulation.setDeviceMetricsOverride",Map.of("width",width,"height",height,
                        "deviceScaleFactor",1,"mobile",false));
                runtime.whenIdentityReady(this::start);
            });
        });
    }

    private synchronized void start() {
        if (closed || session == null) return;
        // Present the same user agent and Client Hints as a desktop Brave window, not HeadlessChrome.
        String ua = runtime.desktopUserAgent();
        JsonObject metadata = runtime.userAgentMetadata();
        if (ua != null && metadata != null)
            command("Emulation.setUserAgentOverride",Map.of("userAgent",ua,"userAgentMetadata",metadata));
        ready=true;
        if (!Sessions.BLANK.equals(url)) command("Page.navigate",Map.of("url",url));
        playback();
    }

    private void command(String method, Map<String,?> params) {
        if (!closed && session!=null) runtime.send(session,method,params,null);
    }
    void evaluate(String expression, Consumer<JsonObject> callback) {
        runtime.send(session,"Runtime.evaluate",Map.of("expression",expression,"returnByValue",true),callback);
    }
    void event(String method, JsonObject data) {
        if (closed) return;
        switch (method) {
            case "Page.screencastFrame" -> {
                if (!paused) frame.set(Base64.getDecoder().decode(data.get("data").getAsString()));
                command("Page.screencastFrameAck",Map.of("sessionId",data.get("sessionId").getAsInt()));
            }
            case "Page.frameNavigated", "Page.navigatedWithinDocument", "Page.loadEventFired" -> {
                if (method.equals("Page.frameNavigated") && data.getAsJsonObject("frame").has("parentId")) return;
                runtime.send(session,"Page.getNavigationHistory",Map.of(), result -> {
                    if (result==null || closed) return;
                    var entries=result.getAsJsonArray("entries");
                    int i=result.get("currentIndex").getAsInt();
                    if (i<0 || i>=entries.size()) return;
                    String next=entries.get(i).getAsJsonObject().get("url").getAsString();
                    if (!Sessions.BLANK.equals(next)) url=next;
                    back=i>0 && !Sessions.BLANK.equals(entries.get(i-1).getAsJsonObject().get("url").getAsString())
                            ? entries.get(i-1).getAsJsonObject().get("id").getAsInt() : -1;
                    forward=i+1<entries.size() ? entries.get(i+1).getAsJsonObject().get("id").getAsInt() : -1;
                });
            }
            case "Inspector.targetCrashed", "Inspector.detached" -> failed=true;
        }
    }

    String getURL() { return url; }
    boolean failed() { return failed || runtime.failed; }
    boolean canGoBack() { return back>=0; }
    boolean canGoForward() { return forward>=0; }
    void goBack() { command("Page.navigateToHistoryEntry",Map.of("entryId",back)); }
    void goForward() { command("Page.navigateToHistoryEntry",Map.of("entryId",forward)); }
    void reload() { command("Page.reload",Map.of()); }
    synchronized void loadURL(String value) {
        url=value;
        if (ready) command("Page.navigate",Map.of("url",value));
    }
    void setFocus(boolean focus) {
        if (focus && !paused) command("Page.bringToFront",Map.of());
    }
    synchronized void suspend(boolean pause) {
        if (paused == pause) return;
        paused=pause;
        if (ready) playback();
    }
    private void playback() {
        if (paused) {
            command("Page.stopScreencast",Map.of());
            command("Runtime.evaluate",Map.of("expression",TabletPlayback.PAUSE));
            command("Emulation.setFocusEmulationEnabled",Map.of("enabled",false));
            command("Page.setWebLifecycleState",Map.of("state","frozen"));
        } else {
            command("Page.setWebLifecycleState",Map.of("state","active"));
            command("Emulation.setFocusEmulationEnabled",Map.of("enabled",true));
            command("Runtime.evaluate",Map.of("expression",TabletPlayback.RESUME));
            command("Page.startScreencast",Map.of("format","jpeg","quality",86,"maxWidth",width,"maxHeight",height));
        }
    }

    // Keep only the latest complete frame. Upload on Minecraft's render thread.
    DynamicTexture texture() {
        if (closed) return null;
        byte[] jpeg=frame.getAndSet(null);
        if (jpeg==null) return texture;
        var bytes=MemoryUtil.memAlloc(jpeg.length);
        try (var stack=MemoryStack.stackPush()) {
            var x=stack.mallocInt(1); var y=stack.mallocInt(1);
            var pixels=STBImage.stbi_load_from_memory(bytes.put(jpeg).flip(),x,y,stack.mallocInt(1),4);
            if (pixels==null) return texture;
            try {
                int w=x.get(0), h=y.get(0);
                if (texture==null || texture.getPixels().getWidth()!=w || texture.getPixels().getHeight()!=h) {
                    if (texture!=null) texture.close();
                    texture=new DynamicTexture("WebDisplays Brave",w,h,false);
                }
                MemoryUtil.memCopy(MemoryUtil.memAddress(pixels),texture.getPixels().getPointer(),4L*w*h);
                texture.upload();
            } finally { STBImage.stbi_image_free(pixels); }
        } finally { MemoryUtil.memFree(bytes); }
        return texture;
    }

    private void mouse(MouseButtonEvent e, boolean down, boolean twice) {
        // SDL button IDs and DevTools pressed-button masks use different orders.
        String name;
        int flag;
        switch (e.button()) {
            case MOUSE_BUTTON_LEFT -> { name="left"; flag=1; }
            case MOUSE_BUTTON_RIGHT -> { name="right"; flag=2; }
            case MOUSE_BUTTON_MIDDLE -> { name="middle"; flag=4; }
            default -> { return; }
        }
        buttons=down ? buttons|flag : buttons&~flag;
        if (down) clickCount=twice ? 2 : 1;
        command("Input.dispatchMouseEvent",Map.of("type",down?"mousePressed":"mouseReleased","button",name,
                "buttons",buttons,"clickCount",clickCount,"x",e.x(),"y",e.y(),"modifiers",modifiers(e),
                "force",down ? 0.5 : 0));
    }
    void onMouseClicked(MouseButtonEvent e, boolean twice) { mouse(e,true,twice); }
    void onMouseReleased(MouseButtonEvent e) { mouse(e,false,false); }
    void onMouseMoved(int x,int y) {
        command("Input.dispatchMouseEvent",Map.of("type","mouseMoved","button","none","x",x,"y",y,
                "buttons",buttons,"force",buttons!=0 ? 0.5 : 0));
    }
    void onMouseScrolled(int x,int y,double dy) {
        command("Input.dispatchMouseEvent",Map.of("type","mouseWheel","button","none","x",x,"y",y,
                "deltaX",0,"deltaY",dy*100,"buttons",buttons));
    }
    private static int modifiers(InputWithModifiers e) {
        return (e.hasAltDown()?1:0)|(e.hasControlDown()?2:0)|(e.hasShiftDown()?8:0);
    }
    void onKeyPressed(KeyEvent e) {
        if (e.hasControlDown() && e.key()==25) {
            insert(Minecraft.getInstance().keyboardHandler.getClipboard());
            return;
        }
        if (e.hasControlDown() && e.key()==6) {
            evaluate("(() => {const e=document.activeElement; return e && e.type !== 'password' && e.selectionStart != null ? e.value.slice(e.selectionStart,e.selectionEnd) : String(window.getSelection())})()",r->{
                if (r==null || !r.getAsJsonObject("result").has("value")) return;
                String value=r.getAsJsonObject("result").get("value").getAsString();
                if (!value.isEmpty()) Minecraft.getInstance().execute(()->Minecraft.getInstance().keyboardHandler.setClipboard(value));
            });
            return;
        }
        key(e,true);
    }
    void onKeyReleased(KeyEvent e) { key(e,false); }
    private void key(KeyEvent e, boolean down) {
        int scan=e.key();
        String name=keyName(e);
        String code=code(scan);
        int vk=vk(scan);
        int location=location(scan);
        int mods=modifiers(e);
        boolean repeat=down && held.contains(scan);
        if (down) held.add(scan); else held.remove(scan);
        if (down) charSent=false;
        lastScan=scan; lastKey=name; lastCode=code; lastVk=vk; lastLocation=location; lastMods=mods;
        var params=keyParams(down ? "rawKeyDown" : "keyUp",name,code,vk,location,mods,repeat);
        if (location==3) params.put("isKeypad",true);
        command("Input.dispatchKeyEvent",params);
        if (down && vk==13) command("Input.dispatchKeyEvent",Map.of("type","char","text","\r",
                "unmodifiedText","\r","key",name,"windowsVirtualKeyCode",13,"nativeVirtualKeyCode",13,"modifiers",mods));
    }
    private static Map<String,Object> keyParams(String type,String key,String code,int vk,int location,int modifiers,boolean repeat) {
        var params=new LinkedHashMap<String,Object>();
        params.put("type",type);
        params.put("key",key);
        if (!code.isEmpty()) params.put("code",code);
        params.put("windowsVirtualKeyCode",vk);
        params.put("nativeVirtualKeyCode",vk);
        params.put("location",location);
        params.put("modifiers",modifiers);
        if (repeat) params.put("autoRepeat",true);
        return params;
    }
    private static String keyName(KeyEvent e) {
        int scan=e.key();
        boolean shift=e.hasShiftDown();
        boolean caps=(e.modifiers() & 0x2000)!=0;
        String special=switch (scan) {
            case 40,88 -> "Enter"; case 41 -> "Escape"; case 42 -> "Backspace"; case 43 -> "Tab"; case 44 -> " ";
            case 57 -> "CapsLock"; case 70 -> "PrintScreen"; case 71 -> "ScrollLock"; case 72 -> "Pause";
            case 73 -> "Insert"; case 74 -> "Home"; case 75 -> "PageUp"; case 76 -> "Delete"; case 77 -> "End";
            case 78 -> "PageDown"; case 79 -> "ArrowRight"; case 80 -> "ArrowLeft"; case 81 -> "ArrowDown";
            case 82 -> "ArrowUp"; case 83 -> "NumLock"; case 84 -> "/"; case 85 -> "*"; case 86 -> "-";
            case 87 -> "+"; case 99 -> "."; case 101 -> "ContextMenu"; case 103 -> "=";
            case 224,228 -> "Control"; case 225,229 -> "Shift"; case 226,230 -> "Alt"; case 227,231 -> "Meta";
            default -> null;
        };
        if (special!=null) return special;
        if (scan>=58 && scan<=69) return "F"+(scan-57);
        if (scan>=89 && scan<=98) return scan==98 ? "0" : Integer.toString(scan-88);
        if (scan>=104 && scan<=115) return "F"+(scan-91);
        int kc=e.keycode();
        if (kc>='a' && kc<='z') {
            char c=(char)kc;
            return Character.toString((shift^caps) ? Character.toUpperCase(c) : c);
        }
        if (shift) {
            String shifted=switch (kc) {
                case '1' -> "!"; case '2' -> "@"; case '3' -> "#"; case '4' -> "$"; case '5' -> "%";
                case '6' -> "^"; case '7' -> "&"; case '8' -> "*"; case '9' -> "("; case '0' -> ")";
                case '-' -> "_"; case '=' -> "+"; case '[' -> "{"; case ']' -> "}"; case '\\' -> "|";
                case ';' -> ":"; case '\'' -> "\""; case '`' -> "~"; case ',' -> "<"; case '.' -> ">"; case '/' -> "?";
                default -> null;
            };
            if (shifted!=null) return shifted;
        }
        return kc>=32 && kc<127 ? Character.toString((char)kc) : "Unidentified";
    }
    private static String code(int scan) {
        if (scan>=4 && scan<=29) return "Key"+(char)('A'+scan-4);
        if (scan>=30 && scan<=38) return "Digit"+(char)('1'+scan-30);
        if (scan==39) return "Digit0";
        if (scan>=58 && scan<=69) return "F"+(scan-57);
        if (scan>=89 && scan<=98) return "Numpad"+(scan==98 ? '0' : (char)('0'+scan-88));
        if (scan>=104 && scan<=115) return "F"+(scan-91);
        return switch (scan) {
            case 40 -> "Enter"; case 41 -> "Escape"; case 42 -> "Backspace"; case 43 -> "Tab";
            case 44 -> "Space"; case 45 -> "Minus"; case 46 -> "Equal"; case 47 -> "BracketLeft";
            case 48 -> "BracketRight"; case 49 -> "Backslash"; case 50 -> "IntlHash"; case 51 -> "Semicolon";
            case 52 -> "Quote"; case 53 -> "Backquote"; case 54 -> "Comma"; case 55 -> "Period";
            case 56 -> "Slash"; case 57 -> "CapsLock"; case 70 -> "PrintScreen"; case 71 -> "ScrollLock";
            case 72 -> "Pause"; case 73 -> "Insert"; case 74 -> "Home"; case 75 -> "PageUp";
            case 76 -> "Delete"; case 77 -> "End"; case 78 -> "PageDown"; case 79 -> "ArrowRight";
            case 80 -> "ArrowLeft"; case 81 -> "ArrowDown"; case 82 -> "ArrowUp"; case 83 -> "NumLock";
            case 84 -> "NumpadDivide"; case 85 -> "NumpadMultiply"; case 86 -> "NumpadSubtract";
            case 87 -> "NumpadAdd"; case 88 -> "NumpadEnter"; case 99 -> "NumpadDecimal";
            case 100 -> "IntlBackslash"; case 101 -> "ContextMenu"; case 102 -> "Power"; case 103 -> "NumpadEqual";
            case 224 -> "ControlLeft"; case 225 -> "ShiftLeft"; case 226 -> "AltLeft"; case 227 -> "MetaLeft";
            case 228 -> "ControlRight"; case 229 -> "ShiftRight"; case 230 -> "AltRight"; case 231 -> "MetaRight";
            default -> "";
        };
    }
    private static int vk(int scan) {
        if (scan>=4 && scan<=29) return 'A'+scan-4;
        if (scan>=30 && scan<=38) return '1'+scan-30;
        if (scan==39) return '0';
        if (scan>=58 && scan<=69) return 112+scan-58;
        if (scan>=89 && scan<=97) return 97+scan-89;
        if (scan==98) return 96;
        if (scan>=104 && scan<=115) return 124+scan-104;
        return switch (scan) {
            case 40 -> 13; case 41 -> 27; case 42 -> 8; case 43 -> 9; case 44 -> 32; case 45 -> 189;
            case 46 -> 187; case 47 -> 219; case 48 -> 221; case 49 -> 220; case 50 -> 226; case 51 -> 186;
            case 52 -> 222; case 53 -> 192; case 54 -> 188; case 55 -> 190; case 56 -> 191; case 57 -> 20;
            case 70 -> 44; case 71 -> 145; case 72 -> 19; case 73 -> 45; case 74 -> 36; case 75 -> 33;
            case 76 -> 46; case 77 -> 35; case 78 -> 34; case 79 -> 39; case 80 -> 37; case 81 -> 40;
            case 82 -> 38; case 83 -> 144; case 84 -> 111; case 85 -> 106; case 86 -> 109; case 87 -> 107;
            case 88 -> 13; case 99 -> 110; case 100 -> 226; case 101 -> 93; case 103 -> 187;
            case 224,228 -> 17; case 225,229 -> 16; case 226,230 -> 18; case 227 -> 91; case 231 -> 92;
            default -> 0;
        };
    }
    private static int location(int scan) {
        if (scan==224 || scan==225 || scan==226 || scan==227) return 1;
        if (scan==228 || scan==229 || scan==230 || scan==231) return 2;
        if ((scan>=84 && scan<=88) || (scan>=89 && scan<=99) || scan==103) return 3;
        return 0;
    }
    private void insert(String value) { command("Input.insertText",Map.of("text",value)); }
    void onCharTyped(CharacterEvent e) {
        String text=e.codepointAsString();
        if (text.equals("\r") || text.equals("\n")) return;
        if (lastScan<0) { insert(text); return; }
        if (held.contains(lastScan)) {
            if (charSent) command("Input.dispatchKeyEvent",
                    keyParams("rawKeyDown",lastKey,lastCode,lastVk,lastLocation,lastMods,true));
            charSent=true;
        }
        var params=new LinkedHashMap<String,Object>();
        params.put("type","char");
        params.put("text",text);
        params.put("unmodifiedText",text);
        params.put("key",text);
        if (!lastCode.isEmpty()) params.put("code",lastCode);
        params.put("windowsVirtualKeyCode",lastVk);
        params.put("nativeVirtualKeyCode",lastVk);
        params.put("location",lastLocation);
        params.put("modifiers",lastMods);
        command("Input.dispatchKeyEvent",params);
    }

    private void destroy() {
        if (session!=null) runtime.pages.remove(session);
        if (target!=null) runtime.send(null,"Target.closeTarget",Map.of("targetId",target),null);
    }
    void close() {
        closed=true;
        destroy();
        if (texture!=null) texture.close();
        frame.set(null);
    }
}
