package com.springframework.murari.playlisttransfer;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.youtube.YouTube;
import com.google.api.services.youtube.model.Playlist;
import com.google.api.services.youtube.model.PlaylistSnippet;
import com.google.api.services.youtube.model.PlaylistStatus;

import java.util.Arrays;

public class YouTubePlaylistCreator {

    private static final String APPLICATION_NAME = "PlaylistTransferSpotifyYoutube";
    private static final GsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();

    private final YouTube youtube;

    public YouTubePlaylistCreator(final String accessToken) throws Exception {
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

    public Playlist createPlaylist(String title, String description) throws Exception {
        PlaylistSnippet snippet = new PlaylistSnippet();
        snippet.setTitle(title);
        snippet.setDescription(description);

        PlaylistStatus status = new PlaylistStatus();
        status.setPrivacyStatus("private");

        Playlist playlist = new Playlist();
        playlist.setSnippet(snippet);
        playlist.setStatus(status);

        YouTube.Playlists.Insert insert = youtube.playlists().insert(Arrays.asList("snippet", "status"), playlist);
        Playlist createdPlaylist = insert.execute();

        System.out.println("Created playlist with ID: " + createdPlaylist.getId());
        return createdPlaylist;
    }
}
