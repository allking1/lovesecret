package com.project.lovesecret.common.web;

import java.util.List;
import java.util.function.Function;

/**
 * The one shape of every list the API returns ({@code .claude/rules/api-design.md}).
 *
 * <p>Pagination is by cursor, not by page number: the client sends back {@code nextCursor} to get
 * the items after the last one it has. Lists such as the diary timeline get new items at the top
 * while someone is reading; with {@code OFFSET} paging those inserts shift every later page, so items
 * show twice or never. A cursor ("after (createdAt, id) of the last item") is stable and uses the
 * {@code (couple_id, created_at, id)} indexes of DATA-MODEL directly.
 *
 * @param items the items of this page, in display order
 * @param nextCursor opaque token for the next page; {@code null} when {@code hasMore} is false
 * @param hasMore whether another page exists
 */
public record PageResponse<T>(List<T> items, String nextCursor, boolean hasMore) {

    public PageResponse {
        items = List.copyOf(items);
        if (hasMore == (nextCursor == null)) {
            throw new IllegalArgumentException("nextCursor must be present exactly when hasMore is true");
        }
    }

    public static <T> PageResponse<T> last(List<T> items) {
        return new PageResponse<>(items, null, false);
    }

    public static <T> PageResponse<T> withNext(List<T> items, String nextCursor) {
        return new PageResponse<>(items, nextCursor, true);
    }

    /** Same page with every item converted, e.g. entities to response DTOs. */
    public <R> PageResponse<R> map(Function<? super T, ? extends R> mapper) {
        return new PageResponse<>(items.stream().<R>map(mapper).toList(), nextCursor, hasMore);
    }
}
