package net.notaglitch.SolarSim;

/** One request to solarsim.fun's cloud saves, through the console's own network code. */
final class CloudHttp {
    static String address = "https://solarsim.fun/api/cloud-saves";
    private final int id;

    private CloudHttp(int id) { this.id = id; }

    static CloudHttp start(String method, String path, String token, String json) { return new CloudHttp(ConsoleNative.httpRequest(method, address + path, token, json)); }

    /** 0 while it is on its way, below 0 if there was no answer */
    int status() { return id < 0 ? -1 : ConsoleNative.httpPollStatus(id); }
    byte[] body() { return ConsoleNative.httpPollBytes(id); }
    void close() { if (id >= 0) ConsoleNative.httpRelease(id); }
}
