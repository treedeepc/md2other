package cn.treedeep.md2other

import com.intellij.DynamicBundle
import org.jetbrains.annotations.Nls
import org.jetbrains.annotations.PropertyKey

private const val BUNDLE = "messages.Md2OtherBundle"

/**
 * 插件动态资源入口，根据 IDE 当前语言加载中文或英文文案。
 */
internal object Md2OtherBundle {
    private val instance = DynamicBundle(Md2OtherBundle::class.java, BUNDLE)

    fun message(
        @PropertyKey(resourceBundle = BUNDLE) key: String,
        vararg params: Any?,
    ): @Nls String = instance.getMessage(key, *params)
}
