package com.marvinformatics.jackson.transformer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.tree.ClassNode;

/// Rewrites a jar or class directory compiled against one Jackson major into the other one and
/// link-checks the result.
///
/// ```java
/// var result = JacksonTransformer.builder(Direction.TO_JACKSON_3)
///     .classpath(List.of(jacksonDatabind3, jacksonCore3, jacksonAnnotations))
///     .build()
///     .transform(Path.of("app.jar"), Path.of("app-jackson3.jar"));
/// ```
public final class JacksonTransformer {

  private static final String VERSIONS = "META-INF/versions/";
  private static final String SERVICES = "META-INF/services/";
  private static final Pattern SIGNATURE =
      Pattern.compile("META-INF/[^/]+\\.(SF|RSA|DSA|EC)", Pattern.CASE_INSENSITIVE);

  private final Direction direction;
  private final List<Path> classpath;
  private final boolean jackson2Defaults;
  private final List<String> excludes;
  private final MappingRules rules;

  private JacksonTransformer(Builder builder) {
    this.direction = builder.direction;
    this.classpath = List.copyOf(builder.classpath);
    this.jackson2Defaults = builder.jackson2Defaults;
    this.excludes = List.copyOf(builder.excludes);
    this.rules = MappingRules.forDirection(direction);
  }

  public static Builder builder(Direction direction) {
    return new Builder(direction);
  }

  public Direction direction() {
    return direction;
  }

  /// Transforms a jar into a jar, or a class directory into a class directory.
  public TransformResult transform(Path input, Path output) {
    try {
      var entries = Files.isDirectory(input) ? readDirectory(input) : readJar(input);
      var result = transform(entries);
      if (Files.isDirectory(input)) {
        writeDirectory(result.entries(), output);
      } else {
        writeJar(result.entries(), output);
      }
      return result.summary();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private record Entry(String name, byte[] content, FileTime time) {
    boolean isClass() {
      return name.endsWith(".class");
    }

    boolean isDirectory() {
      return name.endsWith("/");
    }
  }

  private record Outcome(List<Entry> entries, TransformResult summary) {}

  private record ClassEntry(String prefix, ClassNode node, FileTime time) {}

  private Outcome transform(List<Entry> entries) throws IOException {
    var remapper = new JacksonRemapper(rules);
    var output = new ArrayList<Entry>();
    var classes = new ArrayList<ClassEntry>();
    var resources = 0;
    try (var index = new ClassIndex(classpath)) {
      for (var entry : entries) {
        if (entry.isClass() && !entry.isDirectory()) {
          var node = new ClassNode();
          new ClassReader(entry.content()).accept(new ClassRemapper(node, remapper), 0);
          classes.add(new ClassEntry(versionPrefix(entry.name()), node, entry.time()));
          output.add(null);
        } else if (!SIGNATURE.matcher(entry.name()).matches()) {
          var transformed = transformResource(entry, remapper);
          resources += transformed == entry ? 0 : 1;
          output.add(transformed);
        }
      }
      classes.stream()
          .filter(c -> c.prefix().isEmpty())
          .forEach(c -> index.putOverlay(ClassIndex.ClassInfo.of(c.node())));
      var rewriter = new CallSiteRewriter(index, rules, direction, jackson2Defaults);
      for (var c : classes) {
        rewriter.renameOverrides(c.node());
      }
      classes.stream()
          .filter(c -> c.prefix().isEmpty())
          .forEach(c -> index.putOverlay(ClassIndex.ClassInfo.of(c.node())));
      var checker = new LinkChecker(index, direction, excludeMatcher());
      var problems = new ArrayList<LinkProblem>();
      var floorNotes = new ArrayList<String>();
      var nextClass = 0;
      for (var i = 0; i < output.size(); i++) {
        if (output.get(i) != null) {
          continue;
        }
        var c = classes.get(nextClass++);
        var classFileVersion = c.node().version & 0xFFFF;
        if (classFileVersion >= Opcodes.V1_8) {
          rewriter.rewriteCallSites(c.node());
        }
        if (c.prefix().isEmpty()) {
          index.putOverlay(ClassIndex.ClassInfo.of(c.node()));
        }
        var classProblems = checker.check(c.node());
        if (classFileVersion < Opcodes.V1_8 && !classProblems.isEmpty()) {
          floorNotes.add(
              c.node().name.replace('/', '.')
                  + " is compiled for Java "
                  + (classFileVersion - 44)
                  + "; call sites are only rewritten in Java 8 or newer class files");
        }
        problems.addAll(classProblems);
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        c.node().accept(writer);
        output.set(
            i, new Entry(c.prefix() + c.node().name + ".class", writer.toByteArray(), c.time()));
      }
      var summary =
          new TransformResult(
              classes.size(),
              resources,
              rewriter.rewrites(),
              new LinkReport(problems),
              Stream.concat(rewriter.notes().stream(), floorNotes.stream()).toList());
      return new Outcome(output, summary);
    }
  }

  private static String versionPrefix(String name) {
    if (!name.startsWith(VERSIONS)) {
      return "";
    }
    var end = name.indexOf('/', VERSIONS.length());
    return name.substring(0, end + 1);
  }

  private Entry transformResource(Entry entry, JacksonRemapper remapper) {
    if (!entry.name().startsWith(SERVICES) || entry.isDirectory()) {
      return entry;
    }
    var service = entry.name().substring(SERVICES.length());
    var mappedService = remapper.mapClassName(service);
    var content = new String(entry.content(), StandardCharsets.UTF_8);
    var mappedContent =
        content
            .lines()
            .map(line -> remapper.mapClassName(line.strip()))
            .collect(Collectors.joining("\n", "", "\n"));
    if (mappedService.equals(service) && mappedContent.strip().equals(content.strip())) {
      return entry;
    }
    return new Entry(
        SERVICES + mappedService, mappedContent.getBytes(StandardCharsets.UTF_8), entry.time());
  }

  private Predicate<String> excludeMatcher() {
    var patterns = excludes.stream().map(JacksonTransformer::glob).toList();
    return name -> patterns.stream().anyMatch(p -> p.matcher(name).matches());
  }

  static Pattern glob(String glob) {
    var regex = new StringBuilder();
    for (var i = 0; i < glob.length(); i++) {
      var c = glob.charAt(i) == '/' ? '.' : glob.charAt(i);
      if (c == '*' && i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
        regex.append(".*");
        i++;
      } else if (c == '*') {
        regex.append("[^.]*");
      } else if (c == '?') {
        regex.append("[^.]");
      } else {
        regex.append(Pattern.quote(String.valueOf(c)));
      }
    }
    return Pattern.compile(regex.toString());
  }

  private static List<Entry> readJar(Path jar) throws IOException {
    var entries = new ArrayList<Entry>();
    try (var zip = new ZipFile(jar.toFile())) {
      var iterator = zip.entries();
      while (iterator.hasMoreElements()) {
        var entry = iterator.nextElement();
        try (var in = zip.getInputStream(entry)) {
          entries.add(new Entry(entry.getName(), in.readAllBytes(), entry.getLastModifiedTime()));
        }
      }
    }
    return entries;
  }

  private static List<Entry> readDirectory(Path directory) throws IOException {
    try (var walk = Files.walk(directory)) {
      var files = walk.filter(Files::isRegularFile).sorted().toList();
      var entries = new ArrayList<Entry>();
      for (var file : files) {
        var name = directory.relativize(file).toString().replace('\\', '/');
        entries.add(new Entry(name, Files.readAllBytes(file), Files.getLastModifiedTime(file)));
      }
      return entries;
    }
  }

  private static void writeJar(List<Entry> entries, Path jar) throws IOException {
    if (jar.getParent() != null) {
      Files.createDirectories(jar.getParent());
    }
    try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
      for (var entry : entries) {
        var zipEntry = new ZipEntry(entry.name());
        if (entry.time() != null) {
          zipEntry.setLastModifiedTime(entry.time());
        }
        zip.putNextEntry(zipEntry);
        zip.write(entry.content());
        zip.closeEntry();
      }
    }
  }

  private static void writeDirectory(List<Entry> entries, Path directory) throws IOException {
    for (var entry : entries) {
      if (entry.isDirectory()) {
        continue;
      }
      var file = directory.resolve(entry.name());
      Files.createDirectories(file.getParent());
      Files.write(file, entry.content());
    }
  }

  /// Configures a [JacksonTransformer].
  public static final class Builder {
    private final Direction direction;
    private final List<Path> classpath = new ArrayList<>();
    private final List<String> excludes = new ArrayList<>();
    private boolean jackson2Defaults;

    private Builder(Direction direction) {
      this.direction = direction;
    }

    /// The target Jackson jars plus anything else the link check should resolve against.
    public Builder classpath(List<Path> entries) {
      classpath.addAll(entries);
      return this;
    }

    /// Rewrites `new ObjectMapper()` to `JsonMapper.builderWithJackson2Defaults().build()`.
    public Builder jackson2Defaults(boolean enabled) {
      this.jackson2Defaults = enabled;
      return this;
    }

    /// Class name globs (`**` spans packages, `.` or `/` separates them) whose link errors are
    /// reported as warnings.
    public Builder excludes(List<String> globs) {
      globs.stream().map(String::strip).filter(g -> !g.isEmpty()).forEach(excludes::add);
      return this;
    }

    public JacksonTransformer build() {
      return new JacksonTransformer(this);
    }
  }
}
