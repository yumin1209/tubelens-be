package codepirate.tubelensbe.search.service;

import codepirate.tubelensbe.search.dto.VideoSearchResult;
import codepirate.tubelensbe.search.repository.VideoSearchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class VideoSearchService {

    private final VideoSearchRepository videoSearchRepository;

    public List<VideoSearchResult> searchByKeyword(String keyword, String fuzzinessLevel) {
        return videoSearchRepository.searchByKeyword(keyword, fuzzinessLevel);
    }

    public List<VideoSearchResult> searchByInputOrKeywords(String input, List<String> keywords, String fuzzinessLevel) {
        return videoSearchRepository.searchByInputOrKeywords(input, keywords, fuzzinessLevel);
    }

    public List<VideoSearchResult> searchWithPriority(String input, List<String> keywords, String fuzzinessLevel) {
        List<VideoSearchResult> allResults = searchByInputOrKeywords(input, keywords, fuzzinessLevel);

        Set<String> perfectMatchTitles = allResults.stream()
                .filter(result -> isPerfectMatch(result, input, keywords))
                .map(VideoSearchResult::getTitle)
                .collect(Collectors.toSet());

        Set<String> seenTitles = new HashSet<>();
        return allResults.stream()
                .sorted(byPerfectMatchAndViewCount(perfectMatchTitles))
                .filter(result -> result.getTitle() != null && seenTitles.add(result.getTitle()))
                .toList();
    }

    private boolean isPerfectMatch(VideoSearchResult result, String input, List<String> keywords) {
        if (result.getTitle() == null) return false;

        // 문자열 정규화: 공백, 특수문자 제거 + 소문자 변환
        String normalizedTitle = normalize(result.getTitle());
        String normalizedInput = normalize(input);

        return normalizedTitle.contains(normalizedInput) &&
                keywords.stream().allMatch(k -> normalizedTitle.contains(normalize(k)));
    }

    // 문자열 정규화 메서드
    private String normalize(String str) {
        if (str == null) return "";
        // 공백, -, _, :, ., , 등 특수문자 제거 + 소문자 변환
        return str.replaceAll("[\\s\\-_:.,]", "").toLowerCase();
    }


    private Comparator<VideoSearchResult> byPerfectMatchAndViewCount(Set<String> perfectTitles) {
        return Comparator
                .comparing((VideoSearchResult r) -> perfectTitles.contains(r.getTitle())) // 완전 일치 여부
                .reversed() // true 우선
                .thenComparing(VideoSearchResult::getViewCount, Comparator.reverseOrder());
    }

}
