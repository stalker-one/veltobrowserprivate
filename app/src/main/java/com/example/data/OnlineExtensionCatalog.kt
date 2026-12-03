package com.example.data

import com.example.model.OnlineExtensionCatalogItem

object OnlineExtensionCatalog {
    val defaultCatalog: List<OnlineExtensionCatalogItem> = listOf(
        OnlineExtensionCatalogItem(
            id = "ext_youtube_adblock",
            name = "YouTube Ad & SponsorBlock Total",
            author = "Velto Shield Labs",
            version = "3.4.2",
            description = "Blocks YouTube pre-roll, mid-roll, masthead, and banner ads at both network & DOM layers, mutes/fast-skips unskippable ad slots, and hides promoted Shorts/feed cards.",
            capabilitySummary = "Total YouTube Ad & Sponsor Shield",
            category = "Video & AdBlock",
            rating = "4.9",
            downloadsLabel = "2.4M+",
            scriptKey = "youtube_total_adblock",
            accentIndex = 6,
            tags = listOf("youtube", "ads", "adblock", "sponsor", "sponsorblock", "video", "skip")
        ),
        OnlineExtensionCatalogItem(
            id = "ext_sponsorblock",
            name = "SponsorBlock Auto-Skipper",
            author = "OpenSponsor Community",
            version = "2.8.0",
            description = "Detects and skips sponsored segments, self-promotions, interaction reminders, and channel merch overlays inside YouTube video playback.",
            capabilitySummary = "YouTube Sponsor & Intro Skipper",
            category = "Video & AdBlock",
            rating = "4.9",
            downloadsLabel = "1.8M+",
            scriptKey = "sponsorblock_skip",
            accentIndex = 4,
            tags = listOf("youtube", "sponsor", "sponsorblock", "skip", "promo", "intro")
        ),
        OnlineExtensionCatalogItem(
            id = "ext_cookie_hider",
            name = "Cookie & Consent Auto-Hider",
            author = "CleanWeb Project",
            version = "1.9.4",
            description = "Automatically hides intrusive GDPR cookie banners, newsletter popups, and sticky consent overlays so pages stay clean and fast.",
            capabilitySummary = "Auto-hide cookie & popup banners",
            category = "Privacy",
            rating = "4.8",
            downloadsLabel = "940K+",
            scriptKey = "cookie_hider",
            accentIndex = 3,
            tags = listOf("cookie", "popup", "privacy", "banner", "gdpr", "clean")
        ),
        OnlineExtensionCatalogItem(
            id = "ext_amoled_web",
            name = "AMOLED Pitch-Black Theme",
            author = "Velto Design Studio",
            version = "2.1.0",
            description = "Transforms bright webpages into true #000000 high-contrast OLED surfaces while preserving images, charts, and video clarity.",
            capabilitySummary = "True #000000 OLED webpage theme",
            category = "Themes & Style",
            rating = "4.8",
            downloadsLabel = "760K+",
            scriptKey = "amoled_web",
            accentIndex = 2,
            tags = listOf("theme", "dark", "amoled", "black", "style", "battery")
        ),
        OnlineExtensionCatalogItem(
            id = "ext_reader_font",
            name = "Editorial Reading Font & Focus",
            author = "TypeCraft Labs",
            version = "1.6.5",
            description = "Enhances article legibility with crisp reading typography, balanced line spacing, and automatic distraction dimming.",
            capabilitySummary = "Clean reading typography & layout",
            category = "Fonts & Design",
            rating = "4.7",
            downloadsLabel = "510K+",
            scriptKey = "reader_focus",
            accentIndex = 0,
            tags = listOf("font", "fonts", "reading", "design", "typography", "focus", "style")
        ),
        OnlineExtensionCatalogItem(
            id = "ext_video_boost",
            name = "HTML5 Video Speed & Theater",
            author = "StreamUtils",
            version = "2.3.1",
            description = "Adds instant 1x / 1.5x / 2x playback speed controls and smooth theater boost to HTML5 players across YouTube and the web.",
            capabilitySummary = "Video speed & playback boost",
            category = "Media",
            rating = "4.8",
            downloadsLabel = "620K+",
            scriptKey = "video_boost",
            accentIndex = 1,
            tags = listOf("video", "youtube", "speed", "player", "media")
        ),
        OnlineExtensionCatalogItem(
            id = "ext_utm_stripper",
            name = "Tracking Parameter Stripper",
            author = "PrivacyCore",
            version = "1.5.0",
            description = "Automatically cleans utm_source, fbclid, gclid, and si= tracking parameters from links and shared URLs.",
            capabilitySummary = "Clean URLs & anti-tracking",
            category = "Privacy",
            rating = "4.9",
            downloadsLabel = "430K+",
            scriptKey = "utm_stripper",
            accentIndex = 7,
            tags = listOf("privacy", "tracking", "utm", "url", "shield")
        ),
        OnlineExtensionCatalogItem(
            id = "ext_pastel_glass",
            name = "Velvet Glass Web Accent",
            author = "Velto Design Studio",
            version = "1.2.0",
            description = "Softens sharp webpage borders and scrollbars with smooth modern glassmorphic visual polish.",
            capabilitySummary = "Smooth scrollbar & visual polish",
            category = "Themes & Style",
            rating = "4.6",
            downloadsLabel = "290K+",
            scriptKey = "velvet_polish",
            accentIndex = 5,
            tags = listOf("design", "style", "theme", "ui", "smooth", "scrollbar")
        )
    )
}
