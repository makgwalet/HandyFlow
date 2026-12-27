package za.co.handyflow.platform.shared;

/**
 * What a list is asked for: {@code ?q=&sort=-createdAt&size=50&cursor=&total=true}. A controller takes it as a plain parameter next to its own filters.
 *
 * @param q      words to look for; only a list that names its search columns uses it
 * @param sort   one of the sort names of the list, with a minus in front for the other way round; empty for the usual order
 * @param size   rows in one page: 50 when left out, never more than 200
 * @param cursor {@code nextCursor} of the page before; empty for the first page
 * @param total  true to count everything as well, which costs a second query
 */
public record ListRequest(String q, String sort, Integer size, String cursor, Boolean total) {

    public static final int USUAL = 50, MOST = 200;

    public static final ListRequest FIRST = new ListRequest(null, null, null, null, null);

    int rows() { return size == null ? USUAL : Math.max(1, Math.min(size, MOST)); }

    boolean counts() { return Boolean.TRUE.equals(total); }
}
