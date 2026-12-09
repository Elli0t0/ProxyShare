package io.github.elli0t0.proxyshare.hotspot;

// Contract between the app and the Shizuku user service running in
// the shell process. Transaction codes are explicit and stable:
// never renumber, only append.
interface ITetherService {
    String start(String vpnMode, String dnsServers) = 0;
    String stop() = 2;
    String getStatus() = 4;
    String checkCompatibility() = 7;
    int getContractVersion() = 10;
    // Required by Shizuku: called when the helper is replaced or unbound.
    void destroy() = 16777114;
}
