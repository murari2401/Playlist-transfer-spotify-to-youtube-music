package com.springframework.murari.playlisttransfer;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.youtube.YouTube;
import com.google.api.services.youtube.model.*;

import java.util.Arrays;
import java.util.List;
import java.util.HashSet;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class OptimizedYouTubeService {
    private static final String APPLICATION_NAME = "PlaylistTransferSpotifyYoutube";
    private static final GsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();

    private final YouTube youtube;
    private final ConcurrentHashMap<String, String> searchCache = new ConcurrentHashMap<>();

    public OptimizedYouTubeService(String accessToken) throws Exception {
        HttpTransport httpTransport = GoogleNetHttpTransport.newTrustedTransport();

        HttpRequestInitializer requestInitializer = request -> {
            request.getHeaders().setAuthorization("Bearer " + accessToken);
            request.setConnectTimeout(30000);
            request.setReadTimeout(30000);
        };

        youtube = new YouTube.Builder(httpTransport, JSON_FACTORY, requestInitializer)
                .setApplicationName(APPLICATION_NAME)
                .build();
    }

    // Cached video search to reduce API calls
    public String searchVideoWithCache(String query) {
        // Check cache first
        if (searchCache.containsKey(query)) {
            System.out.println("🎯 Cache hit for: " + query);
            return searchCache.get(query);
        }

        try {
            YouTube.Search.List search = youtube.search().list(Arrays.asList("id"));
            search.setQ(query);
            search.setType(Arrays.asList("video"));
            search.setMaxResults(1L);

            SearchListResponse searchResponse = search.execute();
            List<SearchResult> searchResults = searchResponse.getItems();

            if (searchResults != null && !searchResults.isEmpty()) {
                String videoId = searchResults.get(0).getId().getVideoId();
                searchCache.put(query, videoId); // Cache result
                return videoId;
            }
        } catch (Exception e) {
            System.err.println("Search failed for: " + query + " - " + e.getMessage());
            if (e.getMessage().contains("quotaExceeded")) {
                throw new RuntimeException("YouTube API quota exceeded", e);
            }
        }
        return null;
    }

    public Playlist createPlaylist(String title, String description) throws Exception {
        PlaylistSnippet snippet = new PlaylistSnippet();
        snippet.setTitle(title);
        snippet.setDescription(description);

        PlaylistStatus status = new PlaylistStatus();
        status.setPrivacyStatus("private");

        Playlist playlist = new Playlist();
        playlist.setSnippet(snippet);
        playlist.setStatus(status);

        YouTube.Playlists.Insert insert = youtube.playlists()
                .insert(Arrays.asList("snippet", "status"), playlist);

        return insert.execute();
    }

    public void addVideoToPlaylist(String playlistId, String videoId) throws Exception {
        ResourceId resourceId = new ResourceId();
        resourceId.setKind("youtube#video");
        resourceId.setVideoId(videoId);

        PlaylistItemSnippet snippet = new PlaylistItemSnippet();
        snippet.setPlaylistId(playlistId);
        snippet.setResourceId(resourceId);

        PlaylistItem playlistItem = new PlaylistItem();
        playlistItem.setSnippet(snippet);

        YouTube.PlaylistItems.Insert insert = youtube.playlistItems()
                .insert(Arrays.asList("snippet"), playlistItem);

        insert.execute();
    }

    public int getCacheSize() {
        return searchCache.size();
    }

    public void clearCache() {
        searchCache.clear();
    }

    public List<Playlist> getUserPlaylists() throws Exception {
        YouTube.Playlists.List request = youtube.playlists().list(Arrays.asList("snippet"));
        request.setMine(true);
        request.setMaxResults(50L);

        PlaylistListResponse response = request.execute();
        return response.getItems();
    }

    public Set<String> getExistingVideoIds(String playlistId) throws Exception {
        Set<String> existingVideoIds = new HashSet<>();
        String nextPageToken = null;

        do {
            YouTube.PlaylistItems.List request = youtube.playlistItems()
                    .list(Arrays.asList("snippet"));
            request.setPlaylistId(playlistId);
            request.setMaxResults(50L);
            if (nextPageToken != null) {
                request.setPageToken(nextPageToken);
            }

            PlaylistItemListResponse response = request.execute();

            for (PlaylistItem item : response.getItems()) {
                String videoId = item.getSnippet().getResourceId().getVideoId();
                existingVideoIds.add(videoId);
            }

            nextPageToken = response.getNextPageToken();
        } while (nextPageToken != null);

        System.out.println("🎵 Found " + existingVideoIds.size() + " existing videos in YouTube playlist");
        return existingVideoIds;
    }

}
