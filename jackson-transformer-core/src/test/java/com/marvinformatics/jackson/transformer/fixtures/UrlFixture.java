package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URL;

public class UrlFixture {

  public String read(URL url) throws IOException {
    return new ObjectMapper().readTree(url).toString();
  }
}
