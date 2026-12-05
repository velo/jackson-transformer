def jar = { module, classifier -> new File(basedir, "${module}/target/${module}-1.0-${classifier}.jar") }
def installed = { module, classifier ->
  new File(localRepositoryPath, "com/example/ext/${module}/1.0/${module}-1.0-${classifier}.jar")
}
def log = new File(basedir, 'build.log').text

assert jar('jackson2-module', 'jackson3').isFile()
assert installed('jackson2-module', 'jackson3').isFile()
assert jar('jackson3-module', 'jackson2').isFile()
assert installed('jackson3-module', 'jackson2').isFile()
assert jar('untested-module', 'jackson3').isFile()
assert !jar('skipped-module', 'jackson3').exists()
assert !new File(basedir, 'plain-module/target').list().any { it.contains('-jackson') }

assert log.contains('Detected target: jackson3')
assert log.contains('Detected target: jackson2')
assert log.contains('No jackson-core or jackson-databind dependency; skipping')
assert log.contains('Skipping tests against transformed classes')
assert log.contains('mapper=tools.jackson.databind')
assert log.contains('mapper=com.fasterxml.jackson.databind')
assert log.count('Transformed tests run: 2, failures: 0') == 1
assert log.count('Transformed tests run: 3, failures: 0') == 1
assert !new File(basedir, 'legacy-module/target').list().any { it.contains('-jackson') }
