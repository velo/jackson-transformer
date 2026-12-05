package com.marvinformatics.jackson.transformer.cli.sample;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URL;

public class Remote {

  public JsonNode read(URL url) throws IOException {
    return new ObjectMapper().readTree(url);
  }
}
