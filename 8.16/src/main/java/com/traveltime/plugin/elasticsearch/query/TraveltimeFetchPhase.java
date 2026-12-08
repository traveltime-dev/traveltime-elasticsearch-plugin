package com.traveltime.plugin.elasticsearch.query;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.val;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.QueryVisitor;
import org.elasticsearch.common.document.DocumentField;
import org.elasticsearch.search.fetch.FetchContext;
import org.elasticsearch.search.fetch.FetchSubPhase;
import org.elasticsearch.search.fetch.FetchSubPhaseProcessor;
import org.elasticsearch.search.fetch.StoredFieldsSpec;

public class TraveltimeFetchPhase implements FetchSubPhase {

  private static class ParamFinder extends QueryVisitor {
    private final List<TraveltimeSearchQuery> paramList = new ArrayList<>();

    @Override
    public void visitLeaf(Query query) {
      if (query instanceof TraveltimeSearchQuery) {
        if (((TraveltimeSearchQuery) query).hasOutput()) {
          paramList.add(((TraveltimeSearchQuery) query));
        }
      }
    }

    public TraveltimeSearchQuery getQuery() {
      if (paramList.size() == 1) return paramList.get(0);
      else return null;
    }
  }

  @Override
  public FetchSubPhaseProcessor getProcessor(FetchContext fetchContext) {
    Query query = fetchContext.query();
    val finder = new ParamFinder();
    query.visit(finder);
    TraveltimeSearchQuery traveltimeQuery = finder.getQuery();
    if (traveltimeQuery == null) return null;
    // Null when the query phase produced no times for this shard, or ran in a search whose
    // reader context had no store (see TraveltimeSearchListener).
    PointTimes times = traveltimeQuery.getResults().get();
    if (times == null) return null;
    TraveltimeQueryParameters params = traveltimeQuery.getParams();
    final String output = traveltimeQuery.getOutput();
    final String distanceOutput = traveltimeQuery.getDistanceOutput();

    return new FetchSubPhaseProcessor() {

      @Override
      public void setNextReader(LeafReaderContext readerContext) {}

      @Override
      public void process(HitContext hitContext) throws IOException {
        val docValues = hitContext.reader().getSortedNumericDocValues(params.getField());
        if (docValues == null || !docValues.advanceExact(hitContext.docId())) return;
        val point = docValues.nextValue();
        if (!output.isEmpty() && times.times().containsKey(point)) {
          int tt = times.times().get(point);
          hitContext.hit().setDocumentField(output, new DocumentField(output, List.of(tt)));
        }

        if (!distanceOutput.isEmpty() && times.distances().containsKey(point)) {
          int td = times.distances().get(point);
          hitContext
              .hit()
              .setDocumentField(distanceOutput, new DocumentField(distanceOutput, List.of(td)));
        }
      }

      @Override
      public StoredFieldsSpec storedFieldsSpec() {
        return new StoredFieldsSpec(false, false, Set.of(params.getField()));
      }
    };
  }
}
