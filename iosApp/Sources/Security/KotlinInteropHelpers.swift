// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import Foundation
import WhimSafeCore

/// Shared Kotlin/Native <-> Swift Foundation conversion helpers.
internal extension KotlinByteArray {
    func toData() -> Data {
        var bytes = [UInt8](repeating: 0, count: Int(size))
        for i in 0..<size {
            bytes[Int(i)] = UInt8(bitPattern: get(index: i))
        }
        return Data(bytes)
    }
}

internal extension Data {
    func toKotlinByteArray() -> KotlinByteArray {
        let arr = KotlinByteArray(size: Int32(count))
        withUnsafeBytes { raw in
            guard let ptr = raw.bindMemory(to: Int8.self).baseAddress else { return }
            for i in 0..<count {
                arr.set(index: Int32(i), value: ptr[i])
            }
        }
        return arr
    }
}

internal extension KotlinCharArray {
    func toString() -> String {
        var scalars = String.UnicodeScalarView()
        scalars.reserveCapacity(Int(size))
        for i in 0..<size {
            if let scalar = UnicodeScalar(Int(get(index: i))) {
                scalars.append(scalar)
            }
        }
        return String(scalars)
    }
}

internal extension String {
    func toKotlinCharArray() -> KotlinCharArray {
        let units = Array(utf16)
        let arr = KotlinCharArray(size: Int32(units.count))
        for (idx, codeUnit) in units.enumerated() {
            arr.set(index: Int32(idx), value: codeUnit)
        }
        return arr
    }
}
