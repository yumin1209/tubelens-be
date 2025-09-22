package codepirate.tubelensbe.user.service;

import codepirate.tubelensbe.TubelensBeApplication;
import codepirate.tubelensbe.auth.common.Authority;
import codepirate.tubelensbe.auth.oauth2.service.GoogleTokenRefreshService;
import codepirate.tubelensbe.auth.refreshtoken.RefreshToken;
import codepirate.tubelensbe.auth.refreshtoken.RefreshTokenRepository;
import codepirate.tubelensbe.user.domain.User;
import codepirate.tubelensbe.user.repository.UserRepository;
import com.google.api.client.googleapis.auth.oauth2.GoogleCredential;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.json.jackson2.JacksonFactory;
import com.google.api.services.youtube.YouTube;
import com.google.api.services.youtube.model.ChannelListResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {

    private static final Logger Log = LoggerFactory.getLogger(TubelensBeApplication.class);

    @Value("${spring.security.oauth2.client.registration.google.client-id}")
    private String clientId;

    @Value("${spring.security.oauth2.client.registration.google.client-secret}")
    private String clientSecret;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final GoogleTokenRefreshService googleTokenRefreshService;

    /* ==========================
       OAuth2 사용자 처리
       ========================== */
    public Map<String, Object> processOAuth2User(OAuth2AuthenticationToken oauthToken, OAuth2User oauth2User) {
        String googleId = oauth2User.getAttribute("sub");
        OAuth2TokenInfo tokenInfo = getOAuth2TokenInfo(oauthToken);

        return userRepository.findByGoogleId(googleId)
                .map(user -> processExistingUser(user, tokenInfo))
                .orElseGet(() -> processNewUser(oauth2User, tokenInfo));
    }

    @Transactional
    protected Map<String, Object> processNewUser(OAuth2User oauth2User, OAuth2TokenInfo tokenInfo) {
        String googleId = oauth2User.getAttribute("sub");
        User user = new User(
                googleId,
                oauth2User.getAttribute("name"),
                oauth2User.getAttribute("email"),
                oauth2User.getAttribute("picture"),
                Authority.ROLE_USER
        );

        fetchAndSetChannelId(user);

        return convertUserToMap(user);
    }

    private Map<String, Object> processExistingUser(User user, OAuth2TokenInfo tokenInfo) {
        fetchAndSetChannelId(user);

        if (user.getHire_date() == null) {
            user.setHire_date(java.util.Date.from(Instant.now()));
            userRepository.save(user);
        }

        return convertUserToMap(user);
    }

    /* ==========================
       JWT 사용자 처리
       ========================== */
    public Map<String, Object> processJwtUser(UserDetails userDetails) {
        String username = userDetails.getUsername();

        Optional<User> userOptional = userRepository.findByName(username);

        if (userOptional.isPresent()) {
            return convertUserToMap(userOptional.get());
        }

        Map<String, Object> basicInfo = new HashMap<>();
        basicInfo.put("name", username);
        return basicInfo;
    }

    /* ==========================
       유틸 / DB 변환
       ========================== */
    public Map<String, Object> convertUserToMap(User user) {
        Map<String, Object> userInfo = new HashMap<>();
        userInfo.put("id", user.getId());
        userInfo.put("name", user.getName());
        userInfo.put("email", user.getEmail());

        String pictureUrl = user.getPicture();
        if (pictureUrl != null && !pictureUrl.startsWith("http")) {
            pictureUrl = "https://lh3.googleusercontent.com/a/" + pictureUrl;
        }
        userInfo.put("picture", pictureUrl);
        userInfo.put("googleId", user.getGoogleId());
        userInfo.put("channel_id", user.getChannelId());
        userInfo.put("hire_date", user.getHire_date());
        return userInfo;
    }

    private OAuth2TokenInfo getOAuth2TokenInfo(OAuth2AuthenticationToken oauthToken) {
        String accessToken = null;
        String refreshToken = null;

        OAuth2AuthorizedClient client = authorizedClientService.loadAuthorizedClient(
                oauthToken.getAuthorizedClientRegistrationId(),
                oauthToken.getName()
        );

        if (client != null) {
            accessToken = client.getAccessToken().getTokenValue();
            if (client.getRefreshToken() != null) {
                refreshToken = client.getRefreshToken().getTokenValue();
            }
        }

        return new OAuth2TokenInfo(accessToken, refreshToken);
    }

    /* ==========================
       YouTube API 호출
       ========================== */
    private YouTube getYoutubeClient(User user) throws GeneralSecurityException, IOException {
        HttpTransport httpTransport = GoogleNetHttpTransport.newTrustedTransport();
        JacksonFactory jsonFactory = JacksonFactory.getDefaultInstance();

        if (user.getGoogleAccessToken() == null || user.getGoogleAccessToken().isEmpty()) {
            googleTokenRefreshService.refreshGoogleToken(user);
        }

        GoogleCredential credential = new GoogleCredential.Builder()
                .setTransport(httpTransport)
                .setJsonFactory(jsonFactory)
                .setClientSecrets(clientId, clientSecret)
                .build()
                .setAccessToken(user.getGoogleAccessToken())
                .setRefreshToken(user.getGoogleRefreshToken());

        return new YouTube.Builder(httpTransport, jsonFactory, credential)
                .setApplicationName("TubelensBeApplication")
                .build();
    }

    /* ==========================
       채널 ID 안전하게 처리
       ========================== */
    @Transactional
    public String findByChannelId(String refreshToken) {
        RefreshToken tokenEntity = refreshTokenRepository.findByToken(refreshToken);
        if (tokenEntity == null) {
            throw new RuntimeException("유효하지 않은 토큰입니다.");
        }

        User user = tokenEntity.getUser();

        if (user.getChannelId() == null || user.getChannelId().isEmpty()) {
            fetchAndSetChannelId(user);
        }

        userRepository.flush();

        if (user.getChannelId() == null || user.getChannelId().isEmpty()) {
            throw new RuntimeException("채널 ID가 없습니다. 다시 로그인해주세요.");
        }

        return user.getChannelId();
    }

    @Transactional
    protected void fetchAndSetChannelId(User user) {
        try {
            if (user.getChannelId() != null && !user.getChannelId().isEmpty()) return;

            YouTube youtube = getYoutubeClient(user);
            YouTube.Channels.List request = youtube.channels().list(List.of("id"));
            request.setMine(true);
            ChannelListResponse response = request.execute();

            if (response.getItems().isEmpty()) {
                throw new IllegalStateException("채널 ID를 찾을 수 없습니다.");
            }

            String channelId = response.getItems().get(0).getId();
            user.setChannelId(channelId);
            userRepository.saveAndFlush(user);

            log.info("채널 ID 저장 완료: {}", channelId);
        } catch (Exception e) {
            log.error("YouTube 채널 ID 가져오기 실패: {}", e.getMessage(), e);
            throw new RuntimeException("채널 ID가 없습니다. 다시 로그인해주세요.");
        }
    }

    private record OAuth2TokenInfo(String accessToken, String refreshToken) {}
}
