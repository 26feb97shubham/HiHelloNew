package com.app.hihlo.ui.profile.help

import com.app.hihlo.R

/**
 * Help & FAQ questions and answers, ONE place to edit (Ajay 2026-12-17: "content abhi banayenge").
 *
 * PLACEHOLDERS: the questions come from Ajay's design screenshots; the answers are short sample
 * text until the real content is written. To change the page, edit only this file: add, remove
 * or reorder [Faq] entries in [ALL]; the page builds its sections and chips from it.
 * (The old GET faqs API sends question + answer only, no category, so it isn't used here.)
 */
object FaqContent {

    enum class Category(val label: String, val section: String, val icon: Int) {
        ACCOUNT("Account", "ACCOUNT", R.drawable.ic_sp_user),
        COINS("Coins & Wallet", "COINS & WALLET", R.drawable.ic_sd_buy_coins),
        CALLS("Calls", "CALLS", R.drawable.ic_cx_phone),
        PREMIUM("Premium", "PREMIUM", R.drawable.ic_sd_crown),
        SAFETY("Safety", "SAFETY", R.drawable.ic_help_shield),
    }

    data class Faq(val category: Category, val question: String, val answer: String)

    val ALL: List<Faq> = listOf(
        Faq(Category.ACCOUNT, "What is Hihlo?",
            "Hihlo is a place to share posts, clips, stories and thoughts, and to talk with creators on audio and video calls."),
        Faq(Category.ACCOUNT, "How do I get the blue tick?",
            "Go to Settings \u203A Verification and upload a clear selfie video. Our team reviews it, usually within 24\u201348 hours."),
        Faq(Category.ACCOUNT, "How do I make my account private?",
            "Go to Settings \u203A Account Settings and turn on Private Account. Only people you approve can then see your posts."),
        Faq(Category.ACCOUNT, "How do I change my email or password?",
            "Go to Settings \u203A Account Settings. Tap Email or Password, enter the new one and confirm it."),

        Faq(Category.COINS, "What are coins?",
            "Coins are Hihlo's money. You use them to send gifts and to pay for calls with creators."),
        Faq(Category.COINS, "How do I buy coins?",
            "Go to Settings \u203A Wallet \u203A Buy coins, choose a pack and pay with UPI, card or net banking."),
        Faq(Category.COINS, "How do I withdraw my earnings?",
            "Go to Settings \u203A Earnings \u203A Withdraw. Add your bank or UPI details and complete KYC once."),
        Faq(Category.COINS, "Why is my withdrawal pending?",
            "New withdrawals are checked before they are paid. This usually takes 1\u20133 working days. You can see the status in Transaction History."),

        Faq(Category.CALLS, "How much does a call cost?",
            "Each creator sets their own rate in coins per minute. You see the rate before the call starts."),
        Faq(Category.CALLS, "How do I set my call rate?",
            "Go to Settings \u203A Call Settings \u203A Call Rates and choose your audio and video rate."),
        Faq(Category.CALLS, "How do I stop incoming calls?",
            "Go to Settings \u203A Call Settings \u203A Availability and turn off Available for calls, or choose Busy or Do not disturb."),

        Faq(Category.PREMIUM, "What is Hihlo Premium?",
            "Premium (Plus or Pro) gives you extra features like a profile badge and more reach. See Settings \u203A Hihlo Premium."),
        Faq(Category.PREMIUM, "How do I cancel Premium?",
            "Open the Play Store \u203A Payments & subscriptions \u203A Subscriptions, choose Hihlo and cancel."),

        Faq(Category.SAFETY, "How do I block someone?",
            "Open their profile or post, tap the three-line menu and choose Block. They won't be told."),
        Faq(Category.SAFETY, "How do I report a post or account?",
            "Tap the three-line menu on the post or profile and choose Report. Reports are anonymous."),
    )
}
