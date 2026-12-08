#!/bin/bash

set -e
curl --fail -s -o /dev/null -X PUT "localhost:9200/london" -H 'Content-Type: application/json' -d'
{
  "mappings": {
    "properties": {
      "coords": { "type": "geo_point" }
    }
  }
}
'
curl --fail -s -X POST "localhost:9200/london/_bulk" -H 'Content-Type: application/x-ndjson' --data-binary @part0 -o /dev/null

# Documents with several points: "both" holds the point of "near" and the point of "far"
curl --fail -s -o /dev/null -X PUT "localhost:9200/multi" -H 'Content-Type: application/json' -d'
{
  "mappings": {
    "properties": {
      "coords": { "type": "geo_point" }
    }
  }
}
'
curl --fail -s -o /dev/null -X POST "localhost:9200/multi/_bulk?refresh=true" -H 'Content-Type: application/x-ndjson' --data-binary '{"index": {"_id": "near"}}
{"coords": {"lat": 51.5324547, "lon": -0.1642465}}
{"index": {"_id": "far"}}
{"coords": {"lat": 50.3755, "lon": -4.1427}}
{"index": {"_id": "both"}}
{"coords": [{"lat": 51.5324547, "lon": -0.1642465}, {"lat": 50.3755, "lon": -4.1427}]}
'
