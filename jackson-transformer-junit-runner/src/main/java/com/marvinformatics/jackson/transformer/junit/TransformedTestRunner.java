package com.marvinformatics.jackson.transformer.junit;

import static org.junit.platform.engine.discovery.ClassNameFilter.STANDARD_INCLUDE_PATTERN;
import static org.junit.platform.engine.discovery.ClassNameFilter.excludeClassNamePatterns;
import static org.junit.platform.engine.discovery.ClassNameFilter.includeClassNamePatterns;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClasspathRoots;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

/// Runs every test class under the given class directory on the JUnit Platform, filtered by class
/// name regexes (`!` excludes), and exits non-zero on any failure.
///
/// Its only dependency is the launcher API, which the caller puts on the classpath in the version
/// matching the project's own test engines.
public final class TransformedTestRunner {

  private TransformedTestRunner() {}

  public static void main(String[] args) {
    if (args.length < 1) {
      System.err.println(
          "usage: TransformedTestRunner <test-classes-dir> [class-name-regex | !class-name-regex...]");
      System.exit(2);
    }
    var patterns = Arrays.copyOfRange(args, 1, args.length);
    var includes = Arrays.stream(patterns).filter(p -> !p.startsWith("!")).toArray(String[]::new);
    var excludes =
        Arrays.stream(patterns)
            .filter(p -> p.startsWith("!"))
            .map(p -> p.substring(1))
            .toArray(String[]::new);
    var builder =
        LauncherDiscoveryRequestBuilder.request()
            .selectors(selectClasspathRoots(Set.of(Path.of(args[0]))))
            .filters(
                includeClassNamePatterns(
                    includes.length > 0 ? includes : new String[] {STANDARD_INCLUDE_PATTERN}));
    if (excludes.length > 0) {
      builder.filters(excludeClassNamePatterns(excludes));
    }
    var request = builder.build();
    var summary = new SummaryGeneratingListener();
    LauncherFactory.create().execute(request, summary);
    var result = summary.getSummary();
    var out = new PrintWriter(System.out, true);
    result.printFailuresTo(out, 25);
    out.printf(
        "Transformed tests run: %d, failures: %d, aborted: %d, skipped: %d%n",
        result.getTestsStartedCount(),
        result.getTotalFailureCount(),
        result.getTestsAbortedCount(),
        result.getTestsSkippedCount());
    System.exit(result.getTotalFailureCount() == 0 ? 0 : 1);
  }
}
