package com.springframework.murari.playlisttransfer;

import java.io.*;
import java.util.*;

public class TransferProgress {
    private final String progressFile;
    private Set<String> processedTracks = new HashSet<>();

    public TransferProgress(String playlistId) {
        this.progressFile = "transfer_progress_" + playlistId + ".txt";
        loadProgress();
    }

    public boolean isProcessed(String trackId) {
        return processedTracks.contains(trackId);
    }

    public void markProcessed(String trackId) {
        processedTracks.add(trackId);
        saveProgress();
    }

    private void loadProgress() {
        try (BufferedReader reader = new BufferedReader(new FileReader(progressFile))) {
            String line;
            while ((line = reader.readLine()) != null) {
                processedTracks.add(line.trim());
            }
        } catch (IOException e) {
            // File doesn't exist, starting fresh
        }
    }

    private void saveProgress() {
        try (PrintWriter writer = new PrintWriter(new FileWriter(progressFile))) {
            for (String trackId : processedTracks) {
                writer.println(trackId);
            }
        } catch (IOException e) {
            System.err.println("Failed to save progress: " + e.getMessage());
        }
    }

    public void cleanup() {
        new File(progressFile).delete();
    }
}
