package com.springframework.murari.playlisttransfer;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.youtube.YouTube;
import com.google.api.services.youtube.model.SearchListResponse;
import com.google.api.services.youtube.model.SearchResult;

import java.util.Arrays;
import java.util.List;

public class YouTubeSearcher {

    private static final String APPLICATION_NAME = "PlaylistTransferSpotifyYoutube";
    private static final GsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();

    private final YouTube youtube;

    public YouTubeSearcher(final String accessToken) throws Exception {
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

    public String searchVideo(String query) {
        try {
            YouTube.Search.List search = youtube.search().list(Arrays.asList("id", "snippet"));
            search.setQ(query);
            search.setType(Arrays.asList("video"));
            search.setMaxResults(1L);

            SearchListResponse searchResponse = search.execute();
            List<SearchResult> searchResults = searchResponse.getItems();

            if (searchResults != null && !searchResults.isEmpty()) {
                return searchResults.get(0).getId().getVideoId();
            }
        } catch (Exception e) {
            System.err.println("Error searching YouTube for query '" + query + "': " + e.getMessage());
            e.printStackTrace();
        }
        return null;
    }
}
