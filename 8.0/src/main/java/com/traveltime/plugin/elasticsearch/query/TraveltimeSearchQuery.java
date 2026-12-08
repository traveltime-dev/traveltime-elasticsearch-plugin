package com.traveltime.plugin.elasticsearch.query;

import java.io.IOException;
import java.net.URI;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.search.*;

@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
@Getter
public class TraveltimeSearchQuery extends Query {
  private final TraveltimeQueryParameters params;
  private final Query prefilter;
  private final String output;
  private final String distanceOutput;
  private final URI appUri;
  private final String appId;
  private final String apiKey;

  /**
   * This shard's travel times, held only when {@link #keepsTimes}. Set by the first {@link
   * TraveltimeWeight} to fetch them, or, in a separate fetch request, which parses the query again,
   * by {@link TraveltimeSearchListener}. Read by the fetch phase to add times to hits, and by any
   * later weight for this query, such as the one the fetch phase creates to score hits sorted by
   * another field, instead of calling the API again. Rewrites keep the same holder, and it is left
   * out of equality: it carries results, not query semantics.
   */
  @EqualsAndHashCode.Exclude private final TimesHolder results;

  public boolean hasOutput() {
    return !output.isEmpty() || !distanceOutput.isEmpty();
  }

  /**
   * Whether this query keeps its shard's travel times after the query phase: when hits need them as
   * output, or when the fetch phase scores hits again.
   *
   * <p>A query that keeps times is never query-cached (see {@link TraveltimeWeight#isCacheable}).
   * Lucene's query cache keeps cached queries as its keys, and counts each as about 1 KB, so a
   * cached query holding times would keep them in memory unaccounted for.
   */
  public boolean keepsTimes() {
    return hasOutput() || results.hitsScoredInFetchPhase();
  }

  @Override
  public void visit(QueryVisitor visitor) {
    if (prefilter != null) {
      prefilter.visit(visitor);
    }
    visitor.visitLeaf(this);
  }

  @Override
  public String toString(String field) {
    return String.format("TraveltimeSearchQuery(params = %s, prefilter = %s)", params, prefilter);
  }

  @Override
  public Weight createWeight(IndexSearcher searcher, ScoreMode scoreMode, float boost)
      throws IOException {
    Weight prefilterWeight =
        prefilter != null
            ? searcher.createWeight(prefilter, ScoreMode.COMPLETE_NO_SCORES, 1f)
            : null;
    return new TraveltimeWeight(this, prefilterWeight, boost);
  }

  @Override
  public Query rewrite(IndexReader reader) throws IOException {
    Query newPrefilter = prefilter != null ? prefilter.rewrite(reader) : null;
    if (newPrefilter == prefilter) {
      return super.rewrite(reader);
    } else {
      return new TraveltimeSearchQuery(
          params, newPrefilter, output, distanceOutput, appUri, appId, apiKey, results);
    }
  }
}
