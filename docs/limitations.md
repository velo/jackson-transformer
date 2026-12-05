# Limitations

- **Only what the table and the fallbacks cover is rewritten.** Everything else is reported by
  the link check, never guessed.
- **A mutated mapper is rebuilt only where it can be stored back.** A mutator called on a
  method parameter, on a `final` field of another class, on another object's field or on an
  interface constant outside its initializer stays a link error. `setVisibility`, `setMixIns`
  and the other mutators without a builder method of the same shape are not rewritten. A reader,
  writer or alias taken from the mapper before the call keeps the old configuration; the build
  notes an alias held in another local variable.
- **Call sites are rewritten only in Java 8 or newer class files.** Older classes are renamed to
  the target packages, but their calls are left as they are and the link check reports them. A
  rewrite adds `private static` helper methods, which older class files cannot hold in an
  interface.
- **Jackson 3 exceptions are unchecked.** Code that caught `IOException` to handle a Jackson
  failure still links, but it no longer catches the failure.
- **Dependencies are not transformed.** A library your project uses that is itself compiled
  against Jackson 2 stays as it is. Transform it with the CLI first.
- **3 → 2 is experimental.** It reads the same table backwards. A collection that was turned
  into an iterator is a snapshot, not a live view of the node.
- **Some methods have no equivalent.** The link check names the method; fix the code or exclude
  the class.
