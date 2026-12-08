package com.traveltime.plugin.elasticsearch.query;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.lucene.index.SortedNumericDocValues;
import org.apache.lucene.search.DocIdSetIterator;
import org.apache.lucene.search.FilteredDocIdSetIterator;
import org.apache.lucene.search.Scorer;
import org.apache.lucene.search.Weight;

/** Matches the candidate documents whose point is reachable, scoring shorter times higher. */
public class TraveltimeScorer extends Scorer {
  private final DocIdSetIterator docs;
  private final int limit;
  private final float boost;

  /** Travel time to the current document's point. */
  private int time;

  /**
   * @param candidates documents that all have a value in {@code points}
   */
  public TraveltimeScorer(
      Weight weight,
      DocIdSetIterator candidates,
      SortedNumericDocValues points,
      Long2IntMap pointToTime,
      int limit,
      float boost) {
    super(weight);
    this.limit = limit;
    this.boost = boost;
    this.docs =
        new FilteredDocIdSetIterator(candidates) {
          @Override
          protected boolean match(int doc) {
            try {
              points.advanceExact(doc);
              time = shortestTime(points, pointToTime);
            } catch (IOException e) {
              throw new UncheckedIOException(e);
            }
            return time >= 0;
          }
        };
  }

  /** The shortest time to any of the document's points, or -1 if none of them is reachable. */
  private static int shortestTime(SortedNumericDocValues points, Long2IntMap pointToTime)
      throws IOException {
    int shortest = -1;
    for (int i = points.docValueCount(); i > 0; i--) {
      int time = pointToTime.getOrDefault(points.nextValue(), -1);
      if (time >= 0 && (shortest < 0 || time < shortest)) shortest = time;
    }
    return shortest;
  }

  @Override
  public DocIdSetIterator iterator() {
    return docs;
  }

  /** The score at time zero, the highest {@link #score} returns. */
  @Override
  public float getMaxScore(int upTo) {
    return boost;
  }

  @Override
  public float score() {
    return (boost * (limit - time + 1)) / (limit + 1);
  }

  @Override
  public int docID() {
    return docs.docID();
  }
}
