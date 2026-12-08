package com.traveltime.plugin.elasticsearch.query;

import com.traveltime.plugin.elasticsearch.FetcherSingleton;
import com.traveltime.plugin.elasticsearch.ProtoFetcher;
import com.traveltime.plugin.elasticsearch.util.Util;
import com.traveltime.sdk.dto.common.Coordinates;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Getter;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.ReaderUtil;
import org.apache.lucene.index.SortedNumericDocValues;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.*;
import org.apache.lucene.util.Bits;
import org.apache.lucene.util.DocIdSetBuilder;
import org.elasticsearch.SpecialPermission;

/**
 * Fetches travel times once per shard. The first segment to need a scorer collects the candidate
 * points of every segment in the shard and sends them in one API request; the other segments,
 * possibly on other search threads, wait for and reuse that result. A weight whose query already
 * holds this shard's times makes no request: see {@link TraveltimeSearchQuery#getResults}.
 */
public class TraveltimeWeight extends Weight {
  @Getter private final TraveltimeSearchQuery ttQuery;

  private final Weight prefilter;

  private final float boost;

  private final ProtoFetcher protoFetcher;

  /** Null until the first {@link #shardTimes} call succeeds. Guarded by {@code this}. */
  private ShardTimes shardTimes;

  /**
   * Why the first {@link #shardTimes} call failed, so that segments searched on other threads fail
   * too instead of each calling the API again. Guarded by {@code this}.
   */
  private Exception failure;

  /**
   * @param candidatesByLeaf indexed by {@link LeafReaderContext#ord}: the segment's live documents
   *     that match the prefilter and have a point, or null if there are none
   */
  private static final class ShardTimes {
    private final DocIdSet[] candidatesByLeaf;
    private final PointTimes times;

    ShardTimes(DocIdSet[] candidatesByLeaf, PointTimes times) {
      this.candidatesByLeaf = candidatesByLeaf;
      this.times = times;
    }

    DocIdSet[] candidatesByLeaf() {
      return candidatesByLeaf;
    }

    PointTimes times() {
      return times;
    }
  }

  public TraveltimeWeight(TraveltimeSearchQuery q, Weight prefilter, float boost) {
    super(q);
    ttQuery = q;
    this.prefilter = prefilter;
    this.boost = boost;
    protoFetcher =
        FetcherSingleton.INSTANCE.getFetcher(
            q.getAppUri(), q.getAppId(), q.getApiKey(), SpecialPermission::new);
  }

  @Override
  public Explanation explain(LeafReaderContext context, int doc) {
    return Explanation.noMatch("Cannot provide explanation for traveltime matches");
  }

  @Override
  public Scorer scorer(LeafReaderContext context) throws IOException {
    ShardTimes shard = shardTimes(context);
    DocIdSet candidates = shard.candidatesByLeaf()[context.ord];
    if (candidates == null || shard.times().times().isEmpty()) return null;

    SortedNumericDocValues points =
        context.reader().getSortedNumericDocValues(ttQuery.getParams().getField());
    return new TraveltimeScorer(
        this,
        candidates.iterator(),
        points,
        shard.times().times(),
        ttQuery.getParams().getLimit(),
        boost);
  }

  private synchronized ShardTimes shardTimes(LeafReaderContext anyLeaf) throws IOException {
    if (failure != null) {
      // Lucene adds the exceptions of concurrent slices to the first slice's as suppressed. So this
      // is a new exception, as one cannot suppress itself, and it does not name the original as its
      // cause: if the original suppressed it, that would be a cycle, which Elasticsearch renders
      // until a depth limit. The thread that caught the original reports it; the message is
      // repeated because this exception may be the one reported first.
      throw new IllegalStateException(
          "Fetching travel times for this shard failed: " + failure.getMessage());
    }
    if (shardTimes == null) {
      try {
        shardTimes = fetchShardTimes(ReaderUtil.getTopLevelContext(anyLeaf).leaves());
      } catch (IOException | RuntimeException e) {
        failure = e;
        throw e;
      }
      if (ttQuery.keepsTimes()) {
        ttQuery.getResults().set(shardTimes.times());
      }
    }
    return shardTimes;
  }

  private ShardTimes fetchShardTimes(List<LeafReaderContext> leaves) throws IOException {
    DocIdSet[] candidatesByLeaf = new DocIdSet[leaves.size()];
    LongArrayList points = new LongArrayList();
    LongOpenHashSet seen = new LongOpenHashSet();

    for (LeafReaderContext leaf : leaves) {
      SortedNumericDocValues values =
          leaf.reader().getSortedNumericDocValues(ttQuery.getParams().getField());
      if (values == null) continue;

      DocIdSetIterator docs = values;
      if (prefilter != null) {
        Scorer prefilterScorer = prefilter.scorer(leaf);
        if (prefilterScorer == null) continue;
        docs = ConjunctionDISI.intersectIterators(List.of(prefilterScorer.iterator(), values));
      }

      Bits liveDocs = leaf.reader().getLiveDocs();
      DocIdSetBuilder candidates = new DocIdSetBuilder(leaf.reader().maxDoc());
      boolean anyCandidates = false;
      for (int doc = docs.nextDoc(); doc != DocIdSetIterator.NO_MORE_DOCS; doc = docs.nextDoc()) {
        if (liveDocs != null && !liveDocs.get(doc)) continue;
        for (int i = values.docValueCount(); i > 0; i--) {
          long point = values.nextValue();
          if (seen.add(point)) points.add(point);
        }
        candidates.grow(1).add(doc);
        anyCandidates = true;
      }
      if (anyCandidates) candidatesByLeaf[leaf.ord] = candidates.build();
    }

    PointTimes known = ttQuery.getResults().get();
    return new ShardTimes(candidatesByLeaf, known != null ? known : fetchTimes(points));
  }

  private PointTimes fetchTimes(LongArrayList points) {
    if (points.isEmpty()) return PointTimes.EMPTY;

    TraveltimeQueryParameters params = ttQuery.getParams();
    List<Coordinates> destinations =
        points.longStream().mapToObj(Util::decode).collect(Collectors.toList());
    Long2IntOpenHashMap pointToTime = new Long2IntOpenHashMap(points.size());

    if (params.isIncludeDistance()) {
      Long2IntOpenHashMap pointToDistance = new Long2IntOpenHashMap(points.size());
      var timeDistance =
          protoFetcher.getTimesAndDistances(
              params.getOrigin(),
              destinations,
              params.getLimit(),
              params.getMode(),
              params.getCountry(),
              params.getRequestType());
      List<Integer> times = timeDistance.getLeft();
      List<Integer> distances = timeDistance.getRight();
      for (int index = 0; index < times.size(); index++) {
        if (times.get(index) >= 0) {
          pointToTime.put(points.getLong(index), times.get(index).intValue());
          pointToDistance.put(points.getLong(index), distances.get(index).intValue());
        }
      }
      return new PointTimes(pointToTime, pointToDistance);
    }

    List<Integer> times =
        protoFetcher.getTimes(
            params.getOrigin(),
            destinations,
            params.getLimit(),
            params.getMode(),
            params.getCountry(),
            params.getRequestType());
    for (int index = 0; index < times.size(); index++) {
      if (times.get(index) >= 0) {
        pointToTime.put(points.getLong(index), times.get(index).intValue());
      }
    }
    return new PointTimes(pointToTime, Long2IntMaps.EMPTY_MAP);
  }

  /**
   * Not for a query that keeps its times (see {@link TraveltimeSearchQuery#keepsTimes}): the query
   * cache would keep the times in memory, and a cache hit would skip {@link #scorerSupplier},
   * leaving nothing for the fetch phase.
   */
  @Override
  public void extractTerms(Set<Term> terms) {}

  @Override
  public boolean isCacheable(LeafReaderContext ctx) {
    return !ttQuery.keepsTimes();
  }
}
