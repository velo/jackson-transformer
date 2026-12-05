def jar = new File(basedir, 'target/jackson2-project-1.0-jackson3.jar')
assert jar.isFile()
def log = new File(basedir, 'build.log').text
assert log.contains('Detected target: jackson3')
assert log.contains('Link check passed')
assert log.contains('mapper=com.fasterxml.jackson.databind')
assert log.contains('mapper=tools.jackson.databind')
assert log.contains('Transformed tests run: 2, failures: 0')
