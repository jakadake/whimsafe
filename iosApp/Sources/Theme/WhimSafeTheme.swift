// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import SwiftUI

/// Deep Blue, Brushed Silver, and Electric Cyan design tokens matching Android `Color.kt`.
public enum WhimSafeTheme {
    public static let electricCyan = Color(hex: 0x06B6D4)
    public static let deepBlueHero = Color(hex: 0x0B1F3F)
    public static let iceCyanContainer = Color(hex: 0xE0F7FA)
    public static let midnightInk = Color(hex: 0x0A1628)

    public static let amberCaution = Color(hex: 0xD97706)
    public static let amberContainer = Color(hex: 0xFEF3C7)

    public static let coralDanger = Color(hex: 0xE11D48)
    public static let coralContainer = Color(hex: 0xFFE4E6)

    public static let brushedSilverSurface = Color(hex: 0xEEF3F9)
    public static let slateCard = Color.white
    public static let silverBorder = Color(hex: 0xCBD5E1)
    public static let mutedSlate = Color(hex: 0x475569)

    public static let darkBackground = Color(hex: 0x0A1628)
    public static let darkSurface = Color(hex: 0x0D1C33)
    public static let darkCard = Color(hex: 0x11223E)

    public static let maskedCurrencyText = "$•,•••.••"
}

public enum WhimSafeCurrency {
    /// Formats signed integer cents as USD currency, or fixed-width mask hiding sign and digit count.
    public static func format(cents: Int64, masked: Bool = false) -> String {
        if masked { return WhimSafeTheme.maskedCurrencyText }
        let isNegative = cents < 0
        let absCents = cents == Int64.min ? UInt64(Int64.max) + 1 : UInt64(abs(cents))
        let dollars = absCents / 100
        let remainder = absCents % 100

        let dollarString = String(dollars)
        var grouped = ""
        for (index, ch) in dollarString.enumerated() {
            if index > 0 && (dollarString.count - index) % 3 == 0 {
                grouped.append(",")
            }
            grouped.append(ch)
        }
        let centsString = remainder < 10 ? "0\(remainder)" : "\(remainder)"
        return isNegative ? "-$\(grouped).\(centsString)" : "$\(grouped).\(centsString)"
    }
}

public extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}
