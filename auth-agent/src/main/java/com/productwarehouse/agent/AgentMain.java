package com.productwarehouse.agent;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

/** Standalone entry point: java -jar pw-auth-agent.jar --data-dir ... (token comes from env). */
public final class AgentMain {
    private AgentMain() {}

    public static void main(String[] args) throws Exception {
        Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--")) throw new IllegalArgumentException("未知参数: " + arg);
            if (i + 1 >= args.length) throw new IllegalArgumentException("参数缺少值: " + arg);
            options.put(arg.substring(2), args[++i]);
        }
        String token = firstNonBlank(options.get("token"), System.getenv("PW_AGENT_TOKEN"));
        if (token == null || token.length() < 24) {
            System.err.println("PW_AGENT_TOKEN 必填，至少 24 个字符；该 token 只用于本机后端与认证助手的回环 IPC。");
            System.exit(2);
            return;
        }
        Path dataDir = Path.of(firstNonBlank(options.get("data-dir"), System.getenv("PW_AGENT_DATA_DIR"), "./auth-agent-data"))
                .toAbsolutePath().normalize();
        int peerPort = parsePort(firstNonBlank(options.get("peer-port"), System.getenv("PW_AGENT_PEER_PORT"), "18443"), "peer-port");
        int controlPort = parsePort(firstNonBlank(options.get("control-port"), System.getenv("PW_AGENT_CONTROL_PORT"), "18444"), "control-port");
        if (peerPort == controlPort) throw new IllegalArgumentException("peer-port 与 control-port 不能相同");
        String advertise = firstNonBlank(options.get("advertise-url"), System.getenv("PW_AGENT_ADVERTISE_URL"),
                "https://127.0.0.1:" + peerPort);
        long maxTransfer = Long.parseLong(firstNonBlank(options.get("max-transfer-bytes"),
                System.getenv("PW_AGENT_MAX_TRANSFER_BYTES"), String.valueOf(25L * 1024 * 1024)));
        if (maxTransfer < 1024 || maxTransfer > 200L * 1024 * 1024) throw new IllegalArgumentException("max-transfer-bytes 必须在 1KB 到 200MB 之间");
        boolean discoveryEnabled = parseBoolean(firstNonBlank(options.get("discovery-enabled"),
                System.getenv("PW_AGENT_DISCOVERY_ENABLED"), "false"), "discovery-enabled");
        int discoveryPort = parsePort(firstNonBlank(options.get("discovery-port"),
                System.getenv("PW_AGENT_DISCOVERY_PORT"), String.valueOf(DiscoveryService.DEFAULT_PORT)), "discovery-port");
        if (discoveryPort == peerPort || discoveryPort == controlPort) {
            throw new IllegalArgumentException("discovery-port 不能与 peer-port 或 control-port 相同");
        }
        String discoveryTargetsRaw = firstNonBlank(options.get("discovery-targets"), System.getenv("PW_AGENT_DISCOVERY_TARGETS"));
        java.util.List<String> discoveryTargets = discoveryTargetsRaw == null ? java.util.List.of()
                : java.util.Arrays.stream(discoveryTargetsRaw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();

        AgentStore.AgentConfig config = new AgentStore.AgentConfig(dataDir, advertise, peerPort, controlPort, token,
                maxTransfer, discoveryEnabled, discoveryPort, discoveryTargets);
        AgentStore store = new AgentStore(config);
        AgentServer server = new AgentServer(store);
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "pw-agent-shutdown"));
        System.out.println("pw-auth-agent started: control=http://127.0.0.1:" + controlPort
                + " peer=" + advertise + " dataDir=" + dataDir + " initialized=" + store.status().initialized()
                + " discovery=" + (discoveryEnabled ? "udp/" + discoveryPort : "off"));
        System.out.flush();
        new CountDownLatch(1).await();
    }

    private static int parsePort(String value, String name) {
        int port = Integer.parseInt(value);
        if (port < 1 || port > 65535) throw new IllegalArgumentException(name + " 无效");
        return port;
    }

    private static boolean parseBoolean(String value, String name) {
        if ("true".equalsIgnoreCase(value) || "1".equals(value) || "yes".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value) || "0".equals(value) || "no".equalsIgnoreCase(value)) return false;
        throw new IllegalArgumentException(name + " 必须是 true 或 false");
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v.trim();
        return null;
    }
}
