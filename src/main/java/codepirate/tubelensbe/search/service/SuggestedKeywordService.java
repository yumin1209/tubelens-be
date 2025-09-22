package codepirate.tubelensbe.search.service;

import codepirate.tubelensbe.search.dto.KeywordGroup;
import codepirate.tubelensbe.search.dto.VideoSearchResult;
import codepirate.tubelensbe.search.repository.VideoSearchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class SuggestedKeywordService {

    private final VideoSearchRepository videoSearchRepository;

    // 불용어(stopwords) 리스트
    private static final Set<String> STOPWORDS = Set.of(
            "와", "이", "가", "은", "는", "에", "으로", "에서", "의", "도", "한", "하다"
    );

    public List<KeywordGroup> getStructuredKeywordGroups(String keyword, String fuzzinessLevel) {
        String normalizedInput = normalize(keyword);

        List<VideoSearchResult> prefixResults = videoSearchRepository.searchByPrefix(keyword);
        List<VideoSearchResult> containsResults = videoSearchRepository.searchByContains(keyword);

        Set<String> seenKeys = new HashSet<>();
        List<KeywordGroup> keywordGroups = new ArrayList<>();

        // ---------------------------
        // prefix 결과 처리
        prefixResults.forEach(result -> {
            List<String> tokens = extractTokens(result.getTitle());
            List<String> filteredTokens = filterKeywords(tokens);

            String matchedToken = filteredTokens.stream()
                    .filter(t -> normalize(t).contains(normalizedInput))
                    .findFirst()
                    .orElse(null);

            List<String> selectedKeywords = new ArrayList<>();

            // 1.검색어 포함 토큰 먼저 추가
            if (matchedToken != null) selectedKeywords.add(matchedToken);

            // 2. 의미 있는 토큰 추가 (최대 2개)
            for (String t : filteredTokens) {
                if (selectedKeywords.size() >= 2) break;
                if (!selectedKeywords.contains(t)) selectedKeywords.add(t);
            }

            if (!selectedKeywords.isEmpty()) {
                KeywordGroup group = new KeywordGroup(result.getTitle(), selectedKeywords);
                if (isUniqueKeywordGroup(group, seenKeys)) {
                    keywordGroups.add(group);
                }
            }
        });

        // contains 결과 처리
        containsResults.forEach(result -> {
            List<String> tokens = extractTokens(result.getTitle());
            List<String> filteredTokens = filterKeywords(tokens);

            String matchedToken = filteredTokens.stream()
                    .filter(t -> normalize(t).contains(normalizedInput))
                    .findFirst()
                    .orElse(null);

            if (matchedToken != null) {
                List<String> selectedKeywords = new ArrayList<>();
                selectedKeywords.add(matchedToken);

                for (String t : filteredTokens) {
                    if (selectedKeywords.size() >= 2) break;
                    if (!selectedKeywords.contains(t)) selectedKeywords.add(t);
                }

                if (!selectedKeywords.isEmpty()) {
                    KeywordGroup group = new KeywordGroup(result.getTitle(), selectedKeywords);
                    if (isUniqueKeywordGroup(group, seenKeys)) {
                        keywordGroups.add(group);
                    }
                }
            }
        });

        return keywordGroups;
    }

    // 불용어 제거 + 최소 길이 2
    private List<String> filterKeywords(List<String> tokens) {
        return tokens.stream()
                .filter(t -> !STOPWORDS.contains(normalize(t)))
                .filter(t -> t.length() >= 2)
                .toList();
    }

    // 중복 제거: 제목 + 키워드 정규화 기반
    private boolean isUniqueKeywordGroup(KeywordGroup group, Set<String> seenKeys) {
        String normalizedTitle = normalize(group.getTitle());

        List<String> keywords = group.getKeywords();
        if (keywords == null || keywords.isEmpty()) return false;

        List<String> normalizedKeywords = keywords.stream()
                .map(this::normalize)
                .sorted()
                .toList();

        String key = normalizedTitle + "::" + String.join("::", normalizedKeywords);
        return seenKeys.add(key);
    }

    // 문자열 정규화: 공백 + 특수문자 제거 + 소문자
    private String normalize(String str) {
        if (str == null) return "";
        return str.replaceAll("[\\s\\-_:.,?!]", "").toLowerCase();
    }

    // 안전한 토큰 추출: 한글/영어/숫자 연속 문자열 한 토큰
    private List<String> extractTokens(String text) {
        if (text == null || text.isBlank()) return Collections.emptyList();
        String[] tokens = text.split("[^가-힣a-zA-Z0-9]+");
        return Arrays.stream(tokens).filter(t -> !t.isBlank()).toList();
    }
}
