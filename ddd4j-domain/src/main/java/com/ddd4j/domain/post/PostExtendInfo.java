package com.ddd4j.domain.post;

import com.ddd4j.domain.post.exception.PostStatusNullException;
import com.ddd4j.domain.post.exception.SortOrderNullException;
import org.springframework.util.ObjectUtils;

public record PostExtendInfo(Long parentId, Integer sortOrder, Boolean postStatus) {

    public PostExtendInfo {
        if (ObjectUtils.isEmpty(sortOrder)) {
            throw new SortOrderNullException();
        }
        if (ObjectUtils.isEmpty(postStatus)) {
            throw new PostStatusNullException();
        }
    }
}
