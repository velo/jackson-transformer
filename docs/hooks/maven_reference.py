"""Renders the Maven plugin descriptor into reference/maven-goals.md at build time."""

import os
import xml.etree.ElementTree as ElementTree

DESCRIPTOR = os.environ.get(
    "MAVEN_PLUGIN_DESCRIPTOR",
    "jackson-transformer-maven-plugin/target/classes/META-INF/maven/plugin.xml",
)
PLACEHOLDER = "<!-- maven-goals -->"


def on_page_markdown(markdown, page, config, files):
    if PLACEHOLDER not in markdown:
        return markdown
    descriptor = os.path.join(os.path.dirname(config["config_file_path"]), DESCRIPTOR)
    if not os.path.isfile(descriptor):
        raise FileNotFoundError(f"{descriptor} is missing; run ./mvnw install -DskipTests first")
    plugin = ElementTree.parse(descriptor).getroot()
    return markdown.replace(PLACEHOLDER, "\n".join(goal(m) for m in plugin.iter("mojo")))


def goal(mojo):
    configuration = {
        c.tag: (c.text or "", c.get("default-value", "")) for c in mojo.find("configuration") or []
    }
    rows = [
        "| Parameter | User property | Default | Description |",
        "|---|---|---|---|",
    ]
    for parameter in mojo.iter("parameter"):
        name = parameter.findtext("name")
        if parameter.findtext("editable") == "false" or name == "skipWithoutJackson":
            continue
        expression, default = configuration.get(name, ("", ""))
        prop = expression[2:-1] if expression.startswith("${") else ""
        rows.append(
            f"| `{name}` | {code(prop)} | {code(default)} | "
            f"{parameter.findtext('description', '').strip()} |"
        )
    return "\n".join(
        [
            f"## `{mojo.findtext('goal')}`",
            "",
            mojo.findtext("description", "").strip(),
            "",
            f"Default phase: `{mojo.findtext('phase')}`. "
            f"Resolves `{mojo.findtext('requiresDependencyResolution')}` dependencies.",
            "",
            *rows,
            "",
        ]
    )


def code(value):
    return f"`{value}`" if value else ""
