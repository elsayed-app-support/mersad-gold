package com.mersad.gold.ui

import android.os.Bundle

/** المساعد: شاشة بحالة «محتاج مزوّد». مش بيولّد أي رد. */
class AssistantActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "المساعد")
        addParagraph(body, "محتاج مزوّد — مش بيخترع ردود")
        addParagraph(body, "مفيش مزوّد ذكاء اصطناعي متظبّط، فالمساعد مش هيرد على أي سؤال دلوقتي. مش هيطلع رد تجريبي ولا إجابة مخترعة. لما يتظبّط المزوّد، الشاشة دي هي اللي هتشغّل المحادثة.")
        val c = addCard(body, "قواعد المساعد")
        addParagraph(c, "بيعتمد على البيانات الفعلية اللي جوه النظام بس، ومبيخترعش أسعار ولا مصادر.")
        addParagraph(c, "بيميّز بين المعلوم والمقدّر في كل إجابة.")
        addParagraph(c, "بيوضّح تاريخ ووقت أي معلومة بيقولها.")
        addParagraph(c, "لو المعلومة مش موجودة، بيقول إنها مش موجودة بدل ما يخمّن.")
        addParagraph(c, "مبيدييش توصيات استثمارية قطعية.")
        val d = addCard(body, "المطلوب")
        addParagraph(d, "مزوّد (OpenAI أو Anthropic أو غيره) + مفتاح API + الموديل. المفتاح بيتحفظ على السيرفر مش جوه التطبيق.")
    }
}
