package com.springframework.murari.playlisttransfer;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.youtube.YouTube;
import com.google.api.services.youtube.model.PlaylistItem;
import com.google.api.services.youtube.model.PlaylistItemSnippet;
import com.google.api.services.youtube.model.ResourceId;

import java.util.Arrays;

public class YouTubePlaylistAdder {

    private static final String APPLICATION_NAME = "PlaylistTransferSpotifyYoutube";
    private static final GsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();

    private final YouTube youtube;

    public YouTubePlaylistAdder(final String accessToken) throws Exception {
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

    public PlaylistItem addVideoToPlaylist(String playlistId, String videoId) throws Exception {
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

        PlaylistItem createdItem = insert.execute();
        System.out.println("Added video " + videoId + " to playlist " + playlistId);
        return createdItem;
    }
}
