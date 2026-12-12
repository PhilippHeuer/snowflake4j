package com.github.philippheuer.snowflake4j.util;

import lombok.SneakyThrows;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.Locale;
import java.util.stream.Stream;

public class NodeIdGenerator {

    @NotNull
    public static String getNodeId() {
        // container environment
        if (isRunningInsideContainer()) {
            // use the pod / hostname of the container (k8s / docker / oci)
            if (System.getenv("HOSTNAME") != null && !"localhost".equalsIgnoreCase(System.getenv("HOSTNAME"))) {
                return hashValue(System.getenv("HOSTNAME"));
            }
        }

        // mac-address based id
        try {
            StringBuilder nodeId = new StringBuilder();
            Enumeration<NetworkInterface> networkInterfaces = NetworkInterface.getNetworkInterfaces();
            if (networkInterfaces.hasMoreElements()) {
                while (networkInterfaces.hasMoreElements()) {
                    NetworkInterface networkInterface = networkInterfaces.nextElement();
                    nodeId.append(Arrays.hashCode(networkInterface.getHardwareAddress()));
                }

                return hashValue(nodeId.toString());
            }
        } catch (Exception ex) {
            // ignore
        }

        // fallback: random on startup
        return hashValue(String.valueOf(new SecureRandom().nextInt()));
    }

    /**
     * Checks if this process is running in a container
     *
     * @return true if it's running in a container
     */
    public static Boolean isRunningInsideContainer() {
        if (System.getProperty("os.name", "generic").toLowerCase(Locale.ROOT).contains("win")) {
            return false;
        }

        // kubernetes
        if (System.getenv("KUBERNETES_SERVICE_HOST") != null) {
            return true;
        }

        // podman / docker marker files
        if (new File("/run/.containerenv").exists() || new File("/.dockerenv").exists()) {
            return true;
        }

        // cgroup v1
        if (fileContainsAny("/proc/1/cgroup", "/docker", "/kubepods", "/containerd", "/libpod")) {
            return true;
        }

        // cgroup v2 (cgroup path is "/"): check if the root mount is a container runtime overlay
        return isRootMountContainerOverlay();
    }

    private static boolean isRootMountContainerOverlay() {
        try (Stream<String> stream = Files.lines(Paths.get("/proc/self/mountinfo"))) {
            return stream.anyMatch(line -> {
                // format: id parent major:minor root mountpoint options [optional...] - fstype source superoptions
                int separator = line.indexOf(" - ");
                if (separator < 0) {
                    return false;
                }
                String[] mountFields = line.substring(0, separator).split(" ");
                String[] fsFields = line.substring(separator + 3).split(" ");
                if (mountFields.length < 5 || !"/".equals(mountFields[4]) || fsFields.length < 3 || !fsFields[0].contains("overlay")) {
                    return false;
                }
                String superOptions = fsFields[2];
                return superOptions.contains("/docker/") || superOptions.contains("/containerd/") || superOptions.contains("/containers/storage/");
            });
        } catch (IOException | UncheckedIOException e) {
            return false;
        }
    }

    private static boolean fileContainsAny(String path, String... needles) {
        try (Stream<String> stream = Files.lines(Paths.get(path))) {
            return stream.anyMatch(line -> {
                for (String needle : needles) {
                    if (line.contains(needle)) {
                        return true;
                    }
                }
                return false;
            });
        } catch (IOException | UncheckedIOException e) {
            return false;
        }
    }

    @SneakyThrows
    @ApiStatus.Internal
    public static String hashValue(@NotNull String content) {
        return new BigInteger(1, MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8))).toString(16).substring(0, 16);
    }
}
