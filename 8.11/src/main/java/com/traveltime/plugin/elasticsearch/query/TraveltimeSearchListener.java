package com.traveltime.plugin.elasticsearch.query;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.QueryVisitor;
import org.elasticsearch.index.shard.SearchOperationListener;
import org.elasticsearch.search.internal.ReaderContext;
import org.elasticsearch.search.internal.SearchContext;

/**
 * Carries travel times from the query phase to the fetch phase of the same shard search, for
 * queries that keep them (see {@link TraveltimeSearchQuery#keepsTimes}): to add them to hits, and
 * so that scoring hits in the fetch phase makes no second API request.
 *
 * <p>When the fetch phase runs as its own request, Elasticsearch parses the query again, so the
 * {@link TraveltimeSearchQuery} that the query phase filled is gone. What both phases share is the
 * shard's {@link ReaderContext}: this listener stores the times there after the query phase and
 * hands them to the new query before the fetch phase. They are freed with the reader context, at
 * the end of the search, or when its point in time or scroll closes.
 *
 * <p>Times are stored per query parameters, because searches that share a point in time also share
 * its reader context. Equal parameters give equal times, so results for them are merged.
 */
public class TraveltimeSearchListener implements SearchOperationListener {
  private static final String STORE_KEY = "traveltime.times";

  /**
   * Created here, before the reader context is visible to any search, because {@link
   * ReaderContext#putInContext} is not safe to call concurrently. Some reader contexts are created
   * without this call, such as for the explain API; those never get a store.
   */
  @Override
  public void onNewReaderContext(ReaderContext readerContext) {
    readerContext.putInContext(
        STORE_KEY, new ConcurrentHashMap<TraveltimeQueryParameters, PointTimes>());
  }

  /** Before any weight exists, so that each weight sees whether its query keeps times. */
  @Override
  public void onPreQueryPhase(SearchContext searchContext) {
    markIfHitsScoredInFetchPhase(searchContext);
  }

  @Override
  public void onQueryPhase(SearchContext searchContext, long tookInNanos) {
    Map<TraveltimeQueryParameters, PointTimes> store = store(searchContext);
    if (store == null) return;
    for (TraveltimeSearchQuery query : queriesKeepingTimes(searchContext.query())) {
      PointTimes times = query.getResults().get();
      if (times != null) store.merge(query.getParams(), times, PointTimes::union);
    }
  }

  @Override
  public void onPreFetchPhase(SearchContext searchContext) {
    // A separate fetch request has a newly parsed query, without the mark from the query phase.
    markIfHitsScoredInFetchPhase(searchContext);
    Map<TraveltimeQueryParameters, PointTimes> store = store(searchContext);
    if (store == null) return;
    for (TraveltimeSearchQuery query : queriesKeepingTimes(searchContext.query())) {
      PointTimes times = store.get(query.getParams());
      if (times != null) query.getResults().setIfAbsent(times);
    }
  }

  /** The condition under which FetchScorePhase scores hits: see FetchContext#fetchScores. */
  private static void markIfHitsScoredInFetchPhase(SearchContext searchContext) {
    if (searchContext.sort() == null || !searchContext.trackScores()) return;
    for (TraveltimeSearchQuery query : traveltimeQueries(searchContext.query())) {
      query.getResults().markHitsScoredInFetchPhase();
    }
  }

  private static Map<TraveltimeQueryParameters, PointTimes> store(SearchContext searchContext) {
    return searchContext.readerContext().getFromContext(STORE_KEY);
  }

  private static List<TraveltimeSearchQuery> queriesKeepingTimes(Query query) {
    return traveltimeQueries(query).stream()
        .filter(TraveltimeSearchQuery::keepsTimes)
        .collect(Collectors.toList());
  }

  private static List<TraveltimeSearchQuery> traveltimeQueries(Query query) {
    List<TraveltimeSearchQuery> found = new ArrayList<>();
    query.visit(
        new QueryVisitor() {
          @Override
          public void visitLeaf(Query leaf) {
            if (leaf instanceof TraveltimeSearchQuery) found.add((TraveltimeSearchQuery) leaf);
          }

          /** Into must_not clauses too, which the default skips: they are evaluated as well. */
          @Override
          public QueryVisitor getSubVisitor(BooleanClause.Occur occur, Query parent) {
            return this;
          }
        });
    return found;
  }
}
