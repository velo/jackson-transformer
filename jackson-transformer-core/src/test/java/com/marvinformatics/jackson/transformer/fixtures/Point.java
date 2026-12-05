package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import java.util.List;

@JsonSerialize(using = PointSerializer.class)
public record Point(String label, int x, List<String> tags) {}
