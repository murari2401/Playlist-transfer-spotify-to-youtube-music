package com.springframework.murari.playlisttransfer;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public class ConfigManager {
    private static final Properties properties = new Properties();

    static {
        try (InputStream input = ConfigManager.class.getClassLoader()
                .getResourceAsStream("config.properties")) {
            if (input != null) {
                properties.load(input);
            }
        } catch (IOException e) {
            System.err.println("Failed to load config.properties: " + e.getMessage());
        }
    }

    public static String getSpotifyClientId() {
        return properties.getProperty("spotify.client.id");
    }

    public static String getSpotifyClientSecret() {
        return properties.getProperty("spotify.client.secret");
    }

    public static String getYouTubeClientId() {
        return properties.getProperty("youtube.client.id");
    }

    public static String getYouTubeClientSecret() {
        return properties.getProperty("youtube.client.secret");
    }

    public static int getBatchSize() {
        return Integer.parseInt(properties.getProperty("transfer.batch.size", "50"));
    }

    public static long getRateLimitMs() {
        return Long.parseLong(properties.getProperty("transfer.rate.limit.ms", "1000"));
    }

    public static int getMaxRetries() {
        return Integer.parseInt(properties.getProperty("transfer.max.retries", "3"));
    }
}
