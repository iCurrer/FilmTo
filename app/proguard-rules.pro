# ============================================================================
# Filmto Release 混淆规则
# 规则：仅在确有反射 / 序列化 / JNI 需求时新增条目，并附中文注释说明原因。
# ============================================================================

# Room 生成的实现类按接口命名约定反射加载，保留其构造入口
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Compose 运行时无需额外规则；保留行号便于堆栈定位
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
