plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    // nijatva-guard: "no Google Play Services, no Firebase, no ads" as a build failure
    // rather than a promise. Transitive dependencies count too.
    id("in.nijatva.guard") version "0.1.2" apply false
}
