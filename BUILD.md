# 构建说明

本项目没有使用 Gradle/NeoGradle，直接调用 javac + zip 打包。

## 需要的文件

- JDK 21
- NeoForge 21.1.x 的库目录（.minecraft/libraries）
- 车万女仆 touhoulittlemaid-1.5.3
- 爱憎分明 callresponse 2.2.5

## 编译

```powershell
# 1. 拼 classpath：libraries 下所有 jar（排除旧版本 client/server），
#    再加上 1.21.1 的 srg client、车万女仆、爱憎分明
# 2. 生成 javac 参数文件（路径用正斜杠，避免转义问题）
# 3. javac @argfile
```

完整脚本见提交历史里的构建命令，或参考 `res/META-INF/neoforge.mods.toml` 与目录结构。

## 打包

```
jar 根目录结构：
  META-INF/neoforge.mods.toml
  assets/foxraid/...
  data/foxraid/...
  com/foxdream/raid/*.class
```