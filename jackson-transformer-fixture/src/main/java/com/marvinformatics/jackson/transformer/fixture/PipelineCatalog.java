package com.marvinformatics.jackson.transformer.fixture;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/// Reads pipelines published as JSON documents behind a `URL`.
public class PipelineCatalog {

  private final ObjectMapper mapper = new ObjectMapper();

  public List<String> names(URL catalog) throws IOException {
    var names = new ArrayList<String>();
    mapper
        .readTree(catalog)
        .get("pipelines")
        .elements()
        .forEachRemaining(pipeline -> names.add(pipeline.get("name").asText()));
    return names;
  }

  public Pipeline load(URL pipeline) throws IOException {
    return mapper.readValue(pipeline, Pipeline.class);
  }
}
