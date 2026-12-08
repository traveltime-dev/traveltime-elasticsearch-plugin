package com.traveltime.plugin.elasticsearch.query;

/**
 * One shard's travel times for a {@link TraveltimeSearchQuery}, shared by the query and its
 * rewrites. See {@link TraveltimeSearchQuery#getResults} for who sets and reads it.
 */
public final class TimesHolder {
  private volatile PointTimes times;
  private volatile boolean hitsScoredInFetchPhase;

  /** Null until set. */
  public PointTimes get() {
    return times;
  }

  public void set(PointTimes times) {
    this.times = times;
  }

  /** Sets {@code times} unless times are already held. */
  public synchronized void setIfAbsent(PointTimes times) {
    if (this.times == null) this.times = times;
  }

  /**
   * Whether the fetch phase will score this search's hits with a new weight for the query, which
   * Elasticsearch does for hits sorted by a field when {@code track_scores} is set.
   */
  public boolean hitsScoredInFetchPhase() {
    return hitsScoredInFetchPhase;
  }

  public void markHitsScoredInFetchPhase() {
    hitsScoredInFetchPhase = true;
  }
}
