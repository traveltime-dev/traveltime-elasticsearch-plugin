package com.traveltime.plugin.elasticsearch.query;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * Travel times, and distances when requested, from the origin to destination points, keyed by
 * encoded geo point. Holds only reachable points. Never modified after construction.
 */
public final class PointTimes {
  public static final PointTimes EMPTY =
      new PointTimes(Long2IntMaps.EMPTY_MAP, Long2IntMaps.EMPTY_MAP);

  private final Long2IntMap times;
  private final Long2IntMap distances;

  public PointTimes(Long2IntMap times, Long2IntMap distances) {
    this.times = times;
    this.distances = distances;
  }

  public Long2IntMap times() {
    return times;
  }

  public Long2IntMap distances() {
    return distances;
  }

  /**
   * Both operands must come from queries with equal parameters. Where both hold a point, either
   * time is valid; {@code other}'s is kept.
   */
  public PointTimes union(PointTimes other) {
    Long2IntOpenHashMap mergedTimes = new Long2IntOpenHashMap(times);
    mergedTimes.putAll(other.times);
    Long2IntOpenHashMap mergedDistances = new Long2IntOpenHashMap(distances);
    mergedDistances.putAll(other.distances);
    return new PointTimes(mergedTimes, mergedDistances);
  }
}
