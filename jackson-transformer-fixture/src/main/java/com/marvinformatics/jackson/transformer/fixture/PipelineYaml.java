package com.marvinformatics.jackson.transformer.fixture;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.net.URL;

/// Reads pipelines from YAML with a mapper configured after construction.
public class PipelineYaml {

  private final ObjectMapper mapper = new ObjectMapper(new YAMLFactory());

  public PipelineYaml() {
    mapper.registerModule(
        new SimpleModule().addDeserializer(MemorySize.class, new MemorySizeDeserializer()));
    mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    mapper.enable(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY);
    mapper.disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
  }

  public Pipeline read(String yaml) throws JsonProcessingException {
    return mapper.readValue(yaml, Pipeline.class);
  }

  public Pipeline read(URL yamlUrl) throws IOException {
    return mapper.readValue(yamlUrl, Pipeline.class);
  }

  public String serializeToYaml(Pipeline pipeline) throws JsonProcessingException {
    return mapper.writeValueAsString(pipeline);
  }
}
