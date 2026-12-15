plugins {
    kotlin("jvm") version "2.5.0" apply false
    kotlin("multiplatform") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0" apply false
    kotlin("plugin.compose") version "2.5.0" apply false
    id("com.android.application") version "9.4.1" apply false
    id("com.android.kotlin.multiplatform.library") version "9.4.1" apply false
    id("org.jetbrains.compose") version "1.13.0" apply false
}

tasks.register("packageApks") {
    group = "distribution"
    description = "Build dist/variant-sudoku-debug.apk and dist/variant-sudoku-release.apk."
    dependsOn(":app:packageApks")
}

tasks.register<Copy>("packageWeb") {
    group = "distribution"
    description = "Build dist/play, the static browser app served at /play/."
    val distribution = project(":shared").layout.buildDirectory.dir("dist/wasmJs/productionExecutable")
    dependsOn(":shared:wasmJsBrowserDistribution")
    from(distribution)
    into(layout.projectDirectory.dir("dist/play"))
    exclude("**/*.map")
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    doLast {
        val dir = layout.projectDirectory.dir("dist/play").asFile
        val js = dir.resolve("variant-sudoku.js")
        if (!js.isFile) {
            throw GradleException("The wasm distribution did not write ${js.path}.")
        }
        val htmlFile = dir.resolve("index.html")
        val fromHtml = if (htmlFile.isFile) {
            Regex("""<script\b([^>]*)\bsrc="([^"]+)"([^>]*)>\s*</script>""", RegexOption.IGNORE_CASE)
                .findAll(htmlFile.readText())
                .map { match ->
                    val src = match.groupValues[2].trim().removePrefix("./").removePrefix("/")
                    val attrs = (match.groupValues[1] + " " + match.groupValues[3]).lowercase()
                    src to ("type=\"module\"" in attrs || "type='module'" in attrs)
                }
                .filter { it.first.isNotEmpty() }
                .toList()
        } else {
            emptyList()
        }
        val scripts = fromHtml.ifEmpty { listOf("variant-sudoku.js" to false) }
        htmlFile.writeText(browserPage(scripts))
        dir.resolve("variant-sudoku.js.map").delete()
    }
}

fun browserPage(scripts: List<Pair<String, Boolean>>): String {
    val loads = scripts.joinToString("\n") { (src, module) ->
        val type = if (module) " script.type = \"module\";" else ""
        "      var script = document.createElement(\"script\"); script.src = \"$src\"; script.defer = true;$type document.body.appendChild(script);"
    }
    return """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
  <title>Variant Sudoku</title>
  <style>
    html, body { height: 100%; margin: 0; background: #F6F1E7; color: #24312C; overflow: hidden; touch-action: manipulation; }
    body { font-family: sans-serif; }
    #boot, #unsupported { position: absolute; left: 24px; top: 24px; max-width: 36rem; line-height: 1.45; }
    h1 { font-size: 1.25rem; font-weight: 600; }
  </style>
</head>
<body>
  <div id="boot"><h1>Loading Variant Sudoku…</h1></div>
  <script>
    (function () {
      function unsupported() {
        document.body.innerHTML = '<div id="unsupported"><h1>This browser can\'t run Variant Sudoku</h1><p>The page needs a current Chrome, Edge, Firefox, or Safari, one that can run WebAssembly garbage collection. Update the browser, then reload.</p></div>';
      }
      var ok = false;
      try {
        ok = typeof WebAssembly === "object" && WebAssembly.validate(new Uint8Array([0,97,115,109,1,0,0,0,1,5,1,95,1,120,0]));
      } catch (e) {
        ok = false;
      }
      if (!ok) {
        unsupported();
        return;
      }
      window.addEventListener("unhandledrejection", function (event) {
        var reason = event.reason;
        var name = reason && reason.name;
        if (name === "CompileError" || name === "LinkError") unsupported();
      });
      var boot = document.getElementById("boot");
      var observer = new MutationObserver(function () {
        if (document.querySelector("canvas") && boot && boot.parentNode) boot.parentNode.removeChild(boot);
      });
      observer.observe(document.body, { childList: true, subtree: true });
$loads
    })();
  </script>
</body>
</html>
""".trimIndent() + "\n"
}
