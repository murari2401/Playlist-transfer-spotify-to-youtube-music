package com.springframework.murari.playlisttransfer;

import se.michaelthelin.spotify.SpotifyApi;
import se.michaelthelin.spotify.SpotifyHttpManager;
import se.michaelthelin.spotify.requests.authorization.authorization_code.AuthorizationCodeUriRequest;
import se.michaelthelin.spotify.requests.authorization.authorization_code.AuthorizationCodeRequest;
import se.michaelthelin.spotify.requests.data.playlists.GetPlaylistsItemsRequest;
import se.michaelthelin.spotify.requests.data.playlists.GetListOfCurrentUsersPlaylistsRequest;
import se.michaelthelin.spotify.model_objects.specification.PlaylistTrack;
import se.michaelthelin.spotify.model_objects.specification.Track;
import se.michaelthelin.spotify.model_objects.specification.PlaylistSimplified;
import se.michaelthelin.spotify.model_objects.specification.Paging;
import com.google.api.client.auth.oauth2.AuthorizationCodeRequestUrl;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeTokenRequest;
import com.google.api.client.googleapis.auth.oauth2.GoogleRefreshTokenRequest;
import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.youtube.model.Playlist;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.awt.Desktop;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Collections;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;

public class PlaylistTransferOrchestrator {

    // Spotify OAuth constants
    private static final String SPOTIFY_CLIENT_ID = ConfigManager.getSpotifyClientId();
    private static final String SPOTIFY_CLIENT_SECRET = ConfigManager.getSpotifyClientSecret();
    private static final URI SPOTIFY_REDIRECT_URI = SpotifyHttpManager.makeUri("http://localhost:8888/callback");

    // YouTube OAuth constants
    private static final String YOUTUBE_CLIENT_ID = ConfigManager.getYouTubeClientId();
    private static final String YOUTUBE_CLIENT_SECRET = ConfigManager.getYouTubeClientSecret();
    private static final String YOUTUBE_REDIRECT_URI = "http://localhost:8889/callback";

    private static final NetHttpTransport HTTP_TRANSPORT = new NetHttpTransport();
    private static final GsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();

    private String spotifyAccessToken;
    private String youtubeAccessToken;
    private String spotifyRefreshToken;
    private String youtubeRefreshToken;
    private SpotifyApi spotifyApi;

    public static void main(String[] args) {
        try {
            PlaylistTransferOrchestrator orchestrator = new PlaylistTransferOrchestrator();
            orchestrator.executeTransfer();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void executeTransfer() throws Exception {
        Scanner scanner = new Scanner(System.in);

        // Step 1: Authenticate with Spotify
        System.out.println("=== SPOTIFY AUTHENTICATION ===");
        authenticateSpotify();

        // Step 2: Show user playlists and let them choose
        System.out.println("\n=== YOUR SPOTIFY PLAYLISTS ===");
        String spotifyPlaylistId = selectPlaylistFromList();

        // Step 3: Authenticate with YouTube
        System.out.println("\n=== YOUTUBE AUTHENTICATION ===");
        authenticateYouTube();

        // Step 4: Create YouTube playlist
        System.out.print("Enter title for new YouTube playlist: ");
        String playlistTitle = scanner.nextLine();

        OptimizedYouTubeService youtubeService = new OptimizedYouTubeService(youtubeAccessToken);
        Playlist youtubePlaylist = youtubeService.createPlaylist(playlistTitle, "Transferred from Spotify");

        // Step 5: Transfer tracks
        System.out.println("\n=== TRANSFERRING TRACKS ===");
        optimizedTransferTracks(spotifyPlaylistId, youtubePlaylist.getId());

        System.out.println("\n✅ Playlist transfer completed successfully!");
        scanner.close();
    }

    private void optimizedTransferTracks(String spotifyPlaylistId, String youtubePlaylistId) throws Exception {
        OptimizedYouTubeService youtubeService = new OptimizedYouTubeService(youtubeAccessToken);

        // Create progress tracker
        TransferProgress progress = new TransferProgress(spotifyPlaylistId);

        int batchSize = ConfigManager.getBatchSize();
        int offset = 0;
        int totalTransferred = 0;
        int totalFailed = 0;
        int skipped = 0;
        boolean hasMoreTracks = true;

        System.out.println("🚀 Starting optimized transfer with batching and progress tracking...");

        // Get total tracks
        GetPlaylistsItemsRequest countRequest = spotifyApi.getPlaylistsItems(spotifyPlaylistId)
                .limit(1).offset(0).build();
        int totalTracks = countRequest.execute().getTotal();
        System.out.println("📊 Total tracks to transfer: " + totalTracks);

        while (hasMoreTracks) {
            GetPlaylistsItemsRequest request = spotifyApi.getPlaylistsItems(spotifyPlaylistId)
                    .limit(batchSize)
                    .offset(offset)
                    .build();

            var paging = request.execute();
            PlaylistTrack[] tracks = paging.getItems();

            if (tracks.length == 0) {
                hasMoreTracks = false;
                break;
            }

            System.out.println("📦 Processing batch: tracks " + (offset + 1) + " to " + (offset + tracks.length) + " of " + totalTracks);

            for (PlaylistTrack playlistTrack : tracks) {
                if (playlistTrack.getTrack() instanceof Track) {
                    Track track = (Track) playlistTrack.getTrack();
                    String trackId = track.getId();

                    // Check if already processed
                    if (progress.isProcessed(trackId)) {
                        skipped++;
                        System.out.println("⏭️  Skipping already processed: " + track.getName());
                        continue;
                    }

                    String searchQuery = optimizeSearchQuery(track.getName(), track.getArtists()[0].getName());

                    if (transferSingleTrack(youtubeService, youtubePlaylistId, searchQuery, track.getName())) {
                        totalTransferred++;
                        progress.markProcessed(trackId); // Mark as completed
                        System.out.println("✅ " + totalTransferred + "/" + totalTracks + ". " + track.getName());
                    } else {
                        totalFailed++;
                        progress.markProcessed(trackId); // Mark as attempted (so we don't retry failures)
                        System.out.println("❌ Failed: " + track.getName());
                    }

                    Thread.sleep(ConfigManager.getRateLimitMs());
                }
            }

            offset += batchSize;

            if (tracks.length < batchSize) {
                hasMoreTracks = false;
            }

            System.out.println("📊 Progress: " + totalTransferred + " transferred, " +
                    totalFailed + " failed, " + skipped + " skipped, " + youtubeService.getCacheSize() + " cached");
        }

        System.out.println("\n🎉 Transfer completed!");
        System.out.println("✅ Successfully transferred: " + totalTransferred);
        System.out.println("❌ Failed transfers: " + totalFailed);
        System.out.println("⏭️  Skipped (already processed): " + skipped);
        System.out.println("🎯 Cache hits: " + youtubeService.getCacheSize());

        // Clean up progress file after successful completion
        if (totalFailed == 0) {
            progress.cleanup();
            System.out.println("🧹 Cleaned up progress tracking file");
        }
    }

    private String optimizeSearchQuery(String trackName, String artistName) {
        // Remove special characters and extra words that might confuse search
        String cleanTrack = trackName.replaceAll("[\\(\\)\\[\\]\\{\\}]", "")
                .replaceAll("\\s+", " ")
                .trim();
        String cleanArtist = artistName.replaceAll("[\\(\\)\\[\\]\\{\\}]", "")
                .replaceAll("\\s+", " ")
                .trim();

        return cleanTrack + " " + cleanArtist;
    }

    private boolean transferSingleTrack(OptimizedYouTubeService youtubeService,
                                        String playlistId, String searchQuery, String trackName) {
        int retries = ConfigManager.getMaxRetries();

        for (int attempt = 1; attempt <= retries; attempt++) {
            try {
                String videoId = youtubeService.searchVideoWithCache(searchQuery);
                if (videoId != null) {
                    youtubeService.addVideoToPlaylist(playlistId, videoId);
                    return true;
                } else {
                    return false; // No video found, don't retry
                }
            } catch (Exception e) {
                if (e.getMessage().contains("quotaExceeded")) {
                    System.err.println("🚫 YouTube API quota exceeded!");
                    throw new RuntimeException("API quota exceeded", e);
                }

                if (attempt < retries) {
                    System.err.println("⚠️  Retry " + attempt + "/" + retries + " for: " + trackName);
                    try {
                        Thread.sleep(2000 * attempt); // Exponential backoff
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        }
        return false;
    }

    private String refreshYouTubeToken(String refreshToken) {
        try {
            GoogleRefreshTokenRequest refreshRequest = new GoogleRefreshTokenRequest(
                    HTTP_TRANSPORT,
                    JSON_FACTORY,
                    refreshToken,
                    YOUTUBE_CLIENT_ID,
                    YOUTUBE_CLIENT_SECRET
            );

            GoogleTokenResponse tokenResponse = refreshRequest.execute();
            return tokenResponse.getAccessToken();
        } catch (Exception e) {
            System.err.println("Failed to refresh YouTube token: " + e.getMessage());
            throw new RuntimeException("Token refresh failed", e);
        }
    }

    private String refreshSpotifyToken(String refreshToken) {
        try {
            var refreshRequest = spotifyApi.authorizationCodeRefresh()
                    .refresh_token(refreshToken)
                    .build();

            var authorizationCodeCredentials = refreshRequest.execute();
            return authorizationCodeCredentials.getAccessToken();
        } catch (Exception e) {
            System.err.println("Failed to refresh Spotify token: " + e.getMessage());
            throw new RuntimeException("Spotify token refresh failed", e);
        }
    }

    private String selectPlaylistFromList() throws Exception {
        GetListOfCurrentUsersPlaylistsRequest request = spotifyApi.getListOfCurrentUsersPlaylists()
                .limit(50)
                .offset(0)
                .build();

        Paging<PlaylistSimplified> playlistPaging = request.execute();
        PlaylistSimplified[] playlists = playlistPaging.getItems();

        if (playlists.length == 0) {
            System.out.println("No playlists found in your Spotify account.");
            return null;
        }

        System.out.println("Found " + playlists.length + " playlists:");
        for (int i = 0; i < playlists.length; i++) {
            PlaylistSimplified playlist = playlists[i];
            System.out.println((i + 1) + ". " + playlist.getName() + " (" + playlist.getTracks().getTotal() + " tracks)");
            System.out.println("   ID: " + playlist.getId());
        }

        Scanner scanner = new Scanner(System.in);
        while (true) {
            System.out.print("\nEnter the number (1-" + playlists.length + ") of the playlist to transfer: ");
            try {
                int choice = Integer.parseInt(scanner.nextLine());
                if (choice >= 1 && choice <= playlists.length) {
                    PlaylistSimplified selectedPlaylist = playlists[choice - 1];
                    System.out.println("Selected: " + selectedPlaylist.getName() + " (ID: " + selectedPlaylist.getId() + ")");
                    return selectedPlaylist.getId();
                } else {
                    System.out.println("Invalid choice. Please enter a number between 1 and " + playlists.length);
                }
            } catch (NumberFormatException e) {
                System.out.println("Invalid input. Please enter a valid number.");
            }
        }
    }

    private void authenticateSpotify() throws Exception {
        spotifyApi = new SpotifyApi.Builder()
                .setClientId(SPOTIFY_CLIENT_ID)
                .setClientSecret(SPOTIFY_CLIENT_SECRET)
                .setRedirectUri(SPOTIFY_REDIRECT_URI)
                .build();

        // Build authorization URL
        AuthorizationCodeUriRequest authorizationCodeUriRequest = spotifyApi.authorizationCodeUri()
                .scope("playlist-read-private playlist-modify-private")
                .show_dialog(true)
                .build();

        final URI uri = authorizationCodeUriRequest.execute();
        System.out.println("Open this URL to authorize Spotify: " + uri.toString());

        if (Desktop.isDesktopSupported()) {
            Desktop.getDesktop().browse(uri);
        }

        // Start HTTP server to receive callback
        CountDownLatch spotifyLatch = new CountDownLatch(1);
        HttpServer spotifyServer = HttpServer.create(new InetSocketAddress(8888), 0);
        spotifyServer.createContext("/callback", new SpotifyCallbackHandler(spotifyLatch));
        spotifyServer.setExecutor(null);
        spotifyServer.start();
        System.out.println("Waiting for Spotify authorization...");

        spotifyLatch.await(); // Wait until authorization is complete
        spotifyServer.stop(1);
    }

    private void authenticateYouTube() throws Exception {
        // Build authorization URL
        AuthorizationCodeRequestUrl authorizationUrl = new AuthorizationCodeRequestUrl(
                "https://accounts.google.com/o/oauth2/auth",
                YOUTUBE_CLIENT_ID)
                .setRedirectUri(YOUTUBE_REDIRECT_URI)
                .setScopes(Collections.singletonList("https://www.googleapis.com/auth/youtube"))
                .set("access_type", "offline")
                .set("prompt", "consent");

        System.out.println("Open this URL to authorize YouTube: " + authorizationUrl.build());

        if (Desktop.isDesktopSupported()) {
            Desktop.getDesktop().browse(new URI(authorizationUrl.build()));
        }

        // Start HTTP server to receive callback
        CountDownLatch youtubeLatch = new CountDownLatch(1);
        HttpServer youtubeServer = HttpServer.create(new InetSocketAddress(8889), 0);
        youtubeServer.createContext("/callback", new YouTubeCallbackHandler(youtubeLatch));
        youtubeServer.setExecutor(null);
        youtubeServer.start();
        System.out.println("Waiting for YouTube authorization...");

        youtubeLatch.await(); // Wait until authorization is complete
        youtubeServer.stop(1);
    }

    class SpotifyCallbackHandler implements HttpHandler {
        private final CountDownLatch latch;

        public SpotifyCallbackHandler(CountDownLatch latch) {
            this.latch = latch;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String query = exchange.getRequestURI().getQuery();
            String response = "<html><body><h1>Spotify Authentication successful! You can close this window.</h1></body></html>";

            String code = null;
            if (query != null && query.contains("code=")) {
                for (String param : query.split("&")) {
                    if (param.startsWith("code=")) {
                        code = param.substring(5);
                        break;
                    }
                }
            }

            if (code != null) {
                try {
                    AuthorizationCodeRequest authorizationCodeRequest = spotifyApi.authorizationCode(code).build();
                    var authorizationCodeCredentials = authorizationCodeRequest.execute();

                    spotifyApi.setAccessToken(authorizationCodeCredentials.getAccessToken());
                    spotifyApi.setRefreshToken(authorizationCodeCredentials.getRefreshToken());
                    spotifyAccessToken = authorizationCodeCredentials.getAccessToken();
                    spotifyRefreshToken = authorizationCodeCredentials.getRefreshToken();

                    System.out.println("✅ Spotify authentication successful!");

                } catch (Exception e) {
                    System.err.println("❌ Spotify token exchange failed: " + e.getMessage());
                }
            }

            exchange.sendResponseHeaders(200, response.length());
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(response.getBytes());
            }
            latch.countDown();
        }
    }

    class YouTubeCallbackHandler implements HttpHandler {
        private final CountDownLatch latch;

        public YouTubeCallbackHandler(CountDownLatch latch) {
            this.latch = latch;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String query = exchange.getRequestURI().getQuery();
            String response = "<html><body><h1>YouTube Authentication successful! You can close this window.</h1></body></html>";

            String code = null;
            if (query != null && query.contains("code=")) {
                for (String param : query.split("&")) {
                    if (param.startsWith("code=")) {
                        code = param.substring(5);
                        break;
                    }
                }
            }

            if (code != null) {
                try {
                    GoogleAuthorizationCodeTokenRequest tokenRequest = new GoogleAuthorizationCodeTokenRequest(
                            HTTP_TRANSPORT,
                            JSON_FACTORY,
                            YOUTUBE_CLIENT_ID,
                            YOUTUBE_CLIENT_SECRET,
                            code,
                            YOUTUBE_REDIRECT_URI);

                    var tokenResponse = tokenRequest.execute();
                    youtubeAccessToken = tokenResponse.getAccessToken();
                    youtubeRefreshToken = tokenResponse.getRefreshToken();

                    System.out.println("✅ YouTube authentication successful!");

                } catch (Exception e) {
                    System.err.println("❌ YouTube token exchange failed: " + e.getMessage());
                }
            }

            exchange.sendResponseHeaders(200, response.length());
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(response.getBytes());
            }
            latch.countDown();
        }
    }
}
