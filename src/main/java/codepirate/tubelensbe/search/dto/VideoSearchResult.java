// VideoSearchResult.java
package codepirate.tubelensbe.search.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Data
public class VideoSearchResult {
    private String id;
    private String title;
    private String channelTitle;
    private String thumbnails;
    private String embedHtml;
    private long viewCount;

    // keywords 필드 추가
    private List<String> keywords = new ArrayList<>();

    // getter/setter
    public void setKeywords(List<String> keywords) {
        this.keywords = keywords;
    }

    public List<String> getKeywords() {
        return keywords;
    }

    // 편의 메서드: 기존 키워드에 추가
    public void addKeywords(Collection<String> moreKeywords) {
        if (moreKeywords != null) {
            this.keywords.addAll(moreKeywords);
        }
    }
}
