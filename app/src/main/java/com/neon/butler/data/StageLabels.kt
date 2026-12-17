package com.neon.butler.data

object StageLabels {
    private fun labels(code: String) = when (code) {
        "connect","连接模型" -> "连接中" to "正在连接模型"
        "think","思考中" -> "思考中" to "正在思考"
        "search_web","联网搜索" -> "搜网页" to "正在搜网页"
        "vscreen","操控副屏" -> "控副屏" to "正在操作虚拟副屏"
        "read_file" -> "读文件" to "正在读取文件"
        "view_image","读取画面" -> "看画面" to "正在读取画面"
        "code" -> "写代码" to "正在写代码"
        "summarize","整理回执" -> "汇总中" to "正在汇总结果"
        "report" -> "写报告" to "正在生成报告"
        "queue" -> "排队中" to "等待额度排队"
        "retry","重连重试" -> "重连中" to "正在重连重试"
        else -> "" to "正在处理指令"
    }
    fun short(code: String) = labels(code).first
    fun long(code: String) = labels(code).second
}
