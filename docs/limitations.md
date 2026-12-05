# Limitations

- **Only what the table and the fallbacks cover is rewritten.** Everything else is reported by
  the link check, never guessed. One example: Jackson 3 replaced the `ObjectMapper` mutators
  (`configure`, `registerModule`, `setSerializationInclusion`, …) with builders. Calls to them
  are reported, not rewritten.
- **Jackson 3 exceptions are unchecked.** Code that caught `IOException` to handle a Jackson
  failure still links, but it no longer catches the failure.
- **Dependencies are not transformed.** A library your project uses that is itself compiled
  against Jackson 2 stays as it is. Transform it with the CLI first.
- **3 → 2 is experimental.** It reads the same table backwards. A collection that was turned
  into an iterator is a snapshot, not a live view of the node.
- **Some methods have no equivalent.** `ObjectMapper.readTree(URL)`, for example, does not exist
  in Jackson 3. The link check names the method; fix the code or exclude the class.
