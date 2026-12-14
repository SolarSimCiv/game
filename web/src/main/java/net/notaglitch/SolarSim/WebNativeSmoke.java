package net.notaglitch.SolarSim;
public final class WebNativeSmoke {
    public static void main(String[] args) {
        String frame=WebNativeScreen.frame(1280,720);
        if(!frame.contains("\"screen\":1") || !frame.contains("SOLARSIM") || !frame.contains("New Galaxy"))
            throw new AssertionError("Native title screen did not render");
        System.out.println("JVM_NATIVE_TITLE_OK chars="+frame.length());
    }
}