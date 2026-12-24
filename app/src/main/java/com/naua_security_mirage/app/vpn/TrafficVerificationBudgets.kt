package com.naua_security_mirage.app.vpn

/**
 * Бюджеты проверки трафика после старта ядра (verifyDataPlane).
 *
 * Hysteria 2 — единственный используемый транспорт поверх UDP/QUIC. Первое
 * QUIC-рукопожатие к home-серверам (residential-IP, salamander, мобильные
 * операторы) нередко дольше внутреннего таймаута quic-go (~5 с) и проваливается,
 * при этом повторный дпал через мгновение проходит за доли секунды: путь
 * «прогревается» первой попыткой. Замер 24.12.2026 точной версией ядра
 * приложения (26.6.27, 45cf2898) с точным конфигом NAUA, DE-узел:
 * первый дпал 6.4 с -> `timeout: no recent network activity`, второй — 0.5 с -> успех.
 *
 * Прежние бюджеты (3000/2500 мс) были настроены под TCP-транспорты: они отменяли
 * первый QUIC-дпал раньше его естественного таймаута, путь не прогревался,
 * обе попытки проваливались — «Платный узел недоступен» при рабочем сервере.
 */
object TrafficVerificationBudgets {

    data class Budgets(val firstMs: Int, val secondMs: Int)

    fun forTransport(isHysteria2: Boolean, isCellular: Boolean): Budgets = when {
        isHysteria2 -> Budgets(
            // Окно должно вместить: холодный дпал (до ~6.5 с до отказа quic-go)
            // плюс тёплый повторный дпал (~0.5-2 с, на сотовой сети до ~4 с)
            // в одной проверке. На успех время не влияет: проба возвращается
            // сразу после первого ответа.
            firstMs = 12_000,
            secondMs = if (isCellular) 6_000 else 5_000
        )
        isCellular -> Budgets(firstMs = 5_000, secondMs = 4_000)
        else -> Budgets(firstMs = 3_000, secondMs = 2_500)
    }
}
