package com.project.lovesecret.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PageResponseTest {

    @Test
    void lastPage_hasNoCursor() {
        PageResponse<String> page = PageResponse.last(List.of("a", "b"));
        assertThat(page.hasMore()).isFalse();
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void pageWithNext_carriesCursor() {
        PageResponse<String> page = PageResponse.withNext(List.of("a"), "c1");
        assertThat(page.hasMore()).isTrue();
        assertThat(page.nextCursor()).isEqualTo("c1");
    }

    @Test
    void cursorAndHasMore_mustAgree() {
        assertThatThrownBy(() -> new PageResponse<>(List.of(), "c1", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PageResponse<>(List.of(), null, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void items_areCopied_soLaterChangesDoNotLeakIn() {
        List<String> source = new ArrayList<>(List.of("a"));
        PageResponse<String> page = PageResponse.last(source);
        source.add("b");
        assertThat(page.items()).containsExactly("a");
    }

    @Test
    void map_convertsItemsAndKeepsCursor() {
        PageResponse<Integer> page =
                PageResponse.withNext(List.of("a", "bb"), "c1").map(String::length);
        assertThat(page.items()).containsExactly(1, 2);
        assertThat(page.nextCursor()).isEqualTo("c1");
    }
}
