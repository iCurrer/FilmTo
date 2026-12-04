package com.filmto.app.domain.model

/**
 * 首页照片墙的两种排布方式（D29）。
 *
 * 这两种模式解决的是**两种不同的意图**，不是「新旧两版」：
 *
 * - [STAGGERED] 是**档案**：每张照片只出现一次，能滚到底，用来清点「我拍了多少」。
 *   这是默认值——用户第一次打开时最需要的是「看清全部」，而不是「把玩画面」。
 * - [UNBOUNDED] 是**沉浸**：四向无边界，照片有限但会循环出现。
 *   它的价值在视觉与触感，不在信息完整性。
 *
 * 之所以要拆成两个模式而不是只留一个，是因为它们在「照片重复」这件事上
 * 有根本冲突：档案的前提是每张唯一，无界的前提是内容无限。
 * 硬塞进一个模式，要么档案里出现重复照片让用户怀疑重复导入，
 * 要么无界模式在边界处橡皮筋回弹、变成一块「拖不动的布」。
 */
enum class LayoutMode(val storageKey: String) {

    /** 普通两列瀑布流。整齐、可穷尽、能滚到底。 */
    STAGGERED("staggered"),

    /** 无界拼贴画布。四向无尽，照片循环出现。 */
    UNBOUNDED("unbounded"),
    ;

    companion object {

        /** 默认普通模式：先让用户看清全部，再决定要不要「把玩」。 */
        val DEFAULT = STAGGERED

        /**
         * 无界模式可用的最少照片数。
         *
         * 低于这个数，同一张照片会在**一屏之内**出现两次以上，用户会以为重复导入了。
         * 这与「照片多时看不出循环」是两回事：多的时候重复分散在几屏之外，少的时候挤在眼前。
         * 所以宁可自动退回普通模式，也不给一个让人怀疑数据的画面。
         */
        const val UNBOUNDED_MIN_PHOTOS = 6

        /**
         * 从持久化的字符串还原。
         *
         * 未知值一律回落到默认，而不是抛异常：设置项的值属于用户可迁移数据，
         * 将来删掉某个模式时，老用户的存档不该让应用起不来。
         */
        fun fromStorageKey(key: String?): LayoutMode =
            entries.firstOrNull { it.storageKey == key } ?: DEFAULT

        /**
         * 照片数量是否够撑起无界画布。
         *
         * 单独抽成函数而不是在界面里写 `size >= 6`：这个阈值有两个使用点
         * （首页决定用哪种排布、设置页显示提示文案），写成两处数字迟早会改漏一处。
         */
        fun supportsUnbounded(photoCount: Int): Boolean = photoCount >= UNBOUNDED_MIN_PHOTOS
    }
}
