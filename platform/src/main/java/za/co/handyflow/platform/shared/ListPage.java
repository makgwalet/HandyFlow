package za.co.handyflow.platform.shared;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.function.Function;

/**
 * One page of a list.
 *
 * @param nextCursor send it back as {@code cursor} for the next page; null on the last page
 * @param total      only when it was asked for
 */
public record ListPage<T>(List<T> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextCursor, Long total) {

    public <R> ListPage<R> map(Function<? super T, ? extends R> to) { return new ListPage<>(items.stream().<R>map(to).toList(), nextCursor, total); }
}
