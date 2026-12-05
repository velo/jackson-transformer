def jar = new File(basedir, 'target/transform-and-test-1.0-jackson3.jar')
assert jar.isFile()
def log = new File(basedir, 'build.log').text
assert log.contains('Link check passed')
assert log.contains('Transformed tests run: 2, failures: 0')
