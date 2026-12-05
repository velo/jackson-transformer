def log = new File(basedir, 'build.log').text
assert new File(basedir, 'target/build-extension-1.0-jackson3.jar').isFile()
assert new File(localRepositoryPath, 'com/example/build-extension/1.0/build-extension-1.0-jackson3.jar').isFile()
assert log.contains('Detected target: jackson3')
assert log.contains('mapper=tools.jackson.databind')
assert log.contains('Transformed tests run: 2, failures: 0')
assert log.contains('WARNING com.example.Unsupported')
