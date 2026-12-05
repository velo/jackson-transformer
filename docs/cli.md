# CLI

```shell
java -jar jackson-transformer-cli.jar app.jar app-jackson3.jar
```

The input can be a jar or a class directory. Without `--to`, the CLI picks the direction from
the Jackson classes the input references. A jar has no dependency versions to read, but its
references are exact.

```shell
java -jar jackson-transformer-cli.jar classes/ classes-jackson3/ --to 3 \
    --classpath jackson-databind-3.jar:jackson-core-3.jar:jackson-dataformat-yaml-3.jar \
    --exclude '**.CrdCompatibilityChecker' --jackson2-defaults
```

| Option | |
|---|---|
| `--to 3\|2` | target major, instead of detecting it |
| `-cp`, `--classpath` | jars for the link check. Without it, the CLI uses the Jackson core, databind and annotations jars it bundles. Add the dataformats and modules your code uses |
| `--exclude` | class glob whose link errors only warn; can be repeated |
| `--jackson2-defaults` | `new ObjectMapper()` keeps Jackson 2 defaults |
| `--no-fail` | write the output even when the link check fails |

| Exit code | Meaning |
|---|---|
| 0 | transformed, link check passed |
| 1 | link check failed |
| 2 | the input uses both majors or neither; pass `--to` |
