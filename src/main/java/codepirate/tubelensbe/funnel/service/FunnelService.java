package codepirate.tubelensbe.funnel.service;

import codepirate.tubelensbe.auth.jwt.JwtTokenProvider;
import codepirate.tubelensbe.funnel.Repository.FunnelYoutubeRepository;
import codepirate.tubelensbe.funnel.dto.AnalyticsReportResponse;
import codepirate.tubelensbe.funnel.dto.FunnelResponse;
import codepirate.tubelensbe.user.domain.User;
import codepirate.tubelensbe.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class FunnelService {

    private final FunnelYoutubeRepository funnelYoutubeRepository;
    private final UserRepository userRepository;
    private final JwtTokenProvider jwtTokenProvider;

    public FunnelResponse getFunnel(String jwtToken) {
        try {
            // JWT 토큰에서 사용자 이름 추출
            String token = jwtToken.replace("Bearer ", "");
            String username = jwtTokenProvider.getUsernameFromToken(token);

            // 사용자 정보 찾기
            User user = userRepository.findByName(username)
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

            String channelId = user.getChannelId();
            if (channelId == null || channelId.isEmpty()) {
                throw new RuntimeException("채널 ID가 없습니다. 다시 로그인해주세요.");
            }

            // Google OAuth 토큰으로 YouTube Analytics API 호출
            String googleOAuthToken = "Bearer " + user.getGoogleAccessToken();

            // YouTube Analytics API 호출
            AnalyticsReportResponse funnel = funnelYoutubeRepository.getFunnelResponse(
                    googleOAuthToken,
                    "channel==" + channelId,
                    LocalDate.now().minusMonths(6).format(DateTimeFormatter.ofPattern("yyyy-MM-dd")),
                    LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")),
                    "views,estimatedMinutesWatched",
                    "insightTrafficSourceType",
                    "-views"
            );

            // FunnelResponse 빌드
            FunnelResponse.FunnelResponseBuilder builder = FunnelResponse.builder();

            if (funnel != null && funnel.getRows() != null) {
                for (List<Object> row : funnel.getRows()) {
                    if (row.size() >= 2) {
                        String type = row.get(0).toString();
                        long views = Long.parseLong(row.get(1).toString());

                        switch (type) {
                            case "EXT_URL":
                                builder.EXT_URL(views);
                                break;
                            case "YT_SEARCH":
                                builder.YT_SEARCH(views);
                                break;
                            case "RELATED_VIDEO":
                                builder.RELATED_VIDEO(views);
                                break;
                            case "PLAYLIST":
                                builder.PLAYLIST(views);
                                break;
                            case "SUBSCRIBER":
                                builder.SUBSCRIBER(views);
                                break;
                            case "CHANNEL":
                            case "YT_CHANNEL":
                                builder.CHANNEL(views);
                                break;
                            case "NOTIFICATION":
                                builder.NOTIFICATION(views);
                                break;
                            case "ADVERTISING":
                                builder.ADVERTISING(views);
                                break;
                            default:
                                builder.etc(views);
                                break;
                        }
                    }
                }
            }

            return builder.build();
        } catch (Exception e) {
            log.error("유튜브 퍼널 데이터 가져오기 실패: {}", e.getMessage());
            return FunnelResponse.builder().build();
        }
    }
}
