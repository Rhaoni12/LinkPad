from pathlib import Path

BASE = Path("/home/rhaoni/BtHidRemote")


def patch_file(rel_path: str, replacements: list[tuple[str, str]]):
    path = BASE / rel_path
    assert path.exists(), f"Arquivo não encontrado: {path}"
    content = path.read_text(encoding="utf-8")
    for old, new in replacements:
        assert old in content, f"Trecho não encontrado em {rel_path}:\n{old}"
        assert content.count(old) == 1, f"Trecho ambíguo em {rel_path}:\n{old}"
        content = content.replace(old, new, 1)
    path.write_text(content, encoding="utf-8")
    print(f"OK: {rel_path}")


# 1. Configurar assinatura release em app/build.gradle.kts
patch_file(
    "app/build.gradle.kts",
    [
        (
            'plugins {\n    id("com.android.application")\n    id("org.jetbrains.kotlin.android")\n}',
            'import java.util.Properties\n\nplugins {\n    id("com.android.application")\n    id("org.jetbrains.kotlin.android")\n}\n\nval keystoreProps = Properties().apply {\n    val f = rootProject.file("keystore.properties")\n    if (f.exists()) f.inputStream().use { load(it) }\n}',
        ),
        (
            '    buildTypes {\n        release {\n            isMinifyEnabled = true\n            isShrinkResources = true\n            signingConfig = signingConfigs.getByName("debug")',
            '    signingConfigs {\n        create("release") {\n            storeFile = keystoreProps.getProperty("storeFile")?.let { file(it) }\n            storePassword = keystoreProps.getProperty("storePassword")\n            keyAlias = keystoreProps.getProperty("keyAlias")\n            keyPassword = keystoreProps.getProperty("keyPassword")\n        }\n    }\n\n    buildTypes {\n        release {\n            isMinifyEnabled = true\n            isShrinkResources = true\n            signingConfig = signingConfigs.getByName("release")',
        ),
    ],
)

# 2. Pedir POST_NOTIFICATIONS no Android 13+ em MainActivity.kt
patch_file(
    "app/src/main/java/com/example/bthidremote/MainActivity.kt",
    [
        (
            """        } else {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = perms.filter {""",
            """        } else {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {""",
        ),
    ],
)

print("\nAssinatura release e permissão de notificação configuradas!")
