package com.luckyzyx.luckytool.utils

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.ActionListDialog
import com.luckyzyx.luckytool.ui.compose.components.ChoiceItem
import com.luckyzyx.luckytool.ui.compose.components.DialogHost
import com.luckyzyx.luckytool.ui.compose.components.currentDialogStyle

object DonateUtils {

    /** 主页长按和设置页点击共用渠道、二维码以及捐赠列表入口。 */
    @Composable
    internal fun DonationDialogs(
        visible: Boolean,
        onDismiss: () -> Unit,
        onOpenList: (String) -> Unit,
    ) {
        var qrType by remember { mutableStateOf<Int?>(null) }
        DialogHost(visible = visible) {
            val context = LocalContext.current
            val zh = remember(LocalConfiguration.current) { isZh(context) }
            val listTitle = stringResource(R.string.donation_list)
            val items = buildList {
                add(ChoiceItem("qq", stringResource(R.string.qq)))
                add(ChoiceItem("wechat", stringResource(R.string.wechat)))
                add(ChoiceItem("alipay", stringResource(R.string.alipay)))
                if (!zh) {
                    add(ChoiceItem("patreon", stringResource(R.string.patreon)))
                    add(ChoiceItem("paypal", stringResource(R.string.paypal)))
                }
                add(ChoiceItem("donation_list", listTitle))
            }
            ActionListDialog(
                title = stringResource(R.string.donate),
                items = items,
                onDismiss = onDismiss,
                onSelect = { item ->
                    onDismiss()
                    when (item.key) {
                        "qq" -> qrType = 0
                        "wechat" -> qrType = 1
                        "alipay" -> qrType = 2
                        "patreon" -> context.openUrl("https://www.patreon.com/LuckyTool")
                        "paypal" -> context.openUrl("https://paypal.me/luckyzyx")
                        "donation_list" -> onOpenList(listTitle)
                    }
                },
            )
        }
        DialogHost(request = qrType) { type ->
            DonateQRDialog(type) { qrType = null }
        }
    }

    /**
     * 二维码弹窗：标题是渠道名，二维码与说明放进内容槽。
     *
     * 内容槽排在正文之后，二维码不会被说明挤到上面；横向留白由弹窗外壳补，
     * 这里只负责居中与两段内容的间距。标题为空时（type 不在 0..2）不传标题，
     * 避免画出一条空白标题。只有一个「确定」按钮，放确认位。
     * @param type 捐赠渠道：0 为 QQ、1 为微信、2 为支付宝，其余值无标题且不显示二维码
     * @param onDismiss 关闭弹窗的回调（取消与确定共用）
     */
    @Composable
    private fun DonateQRDialog(type: Int, onDismiss: () -> Unit) {
        val title = when (type) {
            0 -> stringResource(R.string.qq)
            1 -> stringResource(R.string.wechat)
            2 -> stringResource(R.string.alipay)
            else -> ""
        }
        val base64Str = when (type) {
            0 -> Base64CodeUtils.qqCode
            1 -> Base64CodeUtils.wechatCode
            2 -> Base64CodeUtils.alipayCode
            else -> null
        }
        val bitmap = remember(type) { base64Str?.let { base64ToBitmap(it) }?.asImageBitmap() }
        currentDialogStyle().Alert(
            onDismissRequest = onDismiss,
            confirmLabel = stringResource(android.R.string.ok),
            onConfirm = onDismiss,
            title = title.takeIf { it.isNotEmpty() },
            content = {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    bitmap?.let { Image(it, contentDescription = title) }
                    Text(stringResource(R.string.donate_message))
                }
            },
        )
    }
}