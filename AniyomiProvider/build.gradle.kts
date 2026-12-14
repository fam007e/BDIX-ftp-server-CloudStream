dependencies {
    // Provided by CloudStream at runtime.
    val compileOnly by configurations
    compileOnly("androidx.preference:preference:1.2.1")
    compileOnly("androidx.appcompat:appcompat:1.7.1")
}

version = 1

cloudstream {
    description = "Use your installed Aniyomi extensions in CloudStream"
    authors = listOf("fam007e")
    status = 3
    tvTypes = listOf("Others")
}

android {
    namespace = "com.fam007e.aniyomi"
    defaultConfig {
        minSdk = 26
    }
}
