plugins { alias(libs.plugins.kotlin.jvm) }
dependencies {
    api(project(":core:model"))
    api(project(":core:inference-api"))
    api(project(":core:common"))
    api(libs.javax.inject)
    api(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
