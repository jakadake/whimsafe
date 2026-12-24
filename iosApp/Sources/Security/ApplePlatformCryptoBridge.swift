// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import CommonCrypto
import CryptoKit
import Foundation
import Security
import WhimSafeCore
import zlib

/// First-party Apple hardware-accelerated implementation of KMP `PlatformCryptoDelegate`.
/// Register once during SwiftUI app startup:
///   `PlatformCrypto.shared.registerDelegate(provider: ApplePlatformCryptoBridge())`
public final class ApplePlatformCryptoBridge: NSObject, PlatformCryptoDelegate {

    public override init() {
        super.init()
    }

    public func sha256(data: KotlinByteArray) -> KotlinByteArray {
        let input = data.toData()
        let digest = SHA256.hash(data: input)
        return Data(digest).toKotlinByteArray()
    }

    public func sha256Hex(data: KotlinByteArray) -> String {
        let input = data.toData()
        return SHA256.hash(data: input).map { String(format: "%02x", $0) }.joined()
    }

    public func hmacSha256(key: KotlinByteArray, data: KotlinByteArray) -> KotlinByteArray {
        let symKey = SymmetricKey(data: key.toData())
        let mac = HMAC<SHA256>.authenticationCode(for: data.toData(), using: symKey)
        return Data(mac).toKotlinByteArray()
    }

    public func pbkdf2HmacSha256(
        password: KotlinCharArray,
        salt: KotlinByteArray,
        iterations: Int32,
        keyLengthBytes: Int32
    ) -> KotlinByteArray {
        let passwordString = password.toString()
        var passwordBytes = Array(passwordString.utf8)
        let saltData = salt.toData()
        var derived = [UInt8](repeating: 0, count: Int(keyLengthBytes))

        let status = passwordBytes.withUnsafeBufferPointer { pwPtr in
            saltData.withUnsafeBytes { saltPtr in
                derived.withUnsafeMutableBufferPointer { outPtr in
                    CCKeyDerivationPBKDF(
                        CCPBKDFAlgorithm(kCCPBKDF2),
                        pwPtr.baseAddress?.assumingMemoryBound(to: Int8.self),
                        pwPtr.count,
                        saltPtr.bindMemory(to: UInt8.self).baseAddress,
                        saltData.count,
                        CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256),
                        UInt32(iterations),
                        outPtr.baseAddress,
                        Int(keyLengthBytes)
                    )
                }
            }
        }
        // Zero password UTF-8 bytes immediately after derivation
        for idx in passwordBytes.indices { passwordBytes[idx] = 0 }
        precondition(status == kCCSuccess, "CCKeyDerivationPBKDF failed with status \(status)")
        return Data(derived).toKotlinByteArray()
    }

    public func aesGcmEncrypt(
        key: KotlinByteArray,
        iv: KotlinByteArray,
        plaintext: KotlinByteArray,
        aad: KotlinByteArray
    ) -> KotlinByteArray {
        do {
            let symKey = SymmetricKey(data: key.toData())
            let nonce = try AES.GCM.Nonce(data: iv.toData())
            let aadData = aad.toData()
            let sealed = try AES.GCM.seal(plaintext.toData(), using: symKey, nonce: nonce, authenticating: aadData)
            var out = Data()
            out.append(sealed.ciphertext)
            out.append(sealed.tag)
            return out.toKotlinByteArray()
        } catch {
            fatalError("AES-GCM encryption failed: \(error.localizedDescription)")
        }
    }

    public func aesGcmDecrypt(
        key: KotlinByteArray,
        iv: KotlinByteArray,
        ciphertextWithTag: KotlinByteArray,
        aad: KotlinByteArray
    ) -> KotlinByteArray {
        let combined = ciphertextWithTag.toData()
        precondition(combined.count >= 16, "AES-GCM ciphertext missing 16-byte authentication tag.")
        let cipher = combined.prefix(combined.count - 16)
        let tag = combined.suffix(16)
        do {
            let symKey = SymmetricKey(data: key.toData())
            let nonce = try AES.GCM.Nonce(data: iv.toData())
            let box = try AES.GCM.SealedBox(nonce: nonce, ciphertext: cipher, tag: tag)
            let opened = try AES.GCM.open(box, using: symKey, authenticating: aad.toData())
            return opened.toKotlinByteArray()
        } catch {
            // Propagate auth failure back to KMP VaultBackupCrypto (mapped to VaultSecurityException)
            NSException(
                name: NSExceptionName("WhimSafeCryptoException"),
                reason: "AES-GCM authentication failed: \(error.localizedDescription)",
                userInfo: nil
            ).raise()
            return KotlinByteArray(size: 0)
        }
    }

    public func randomBytes(length: Int32) -> KotlinByteArray {
        precondition(length >= 0, "Length must be non-negative")
        if length == 0 { return KotlinByteArray(size: 0) }
        var bytes = [UInt8](repeating: 0, count: Int(length))
        let status = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        precondition(status == errSecSuccess, "SecRandomCopyBytes failed with status \(status)")
        return Data(bytes).toKotlinByteArray()
    }

    public func constantTimeEquals(a: KotlinByteArray, b: KotlinByteArray) -> Bool {
        if a.size != b.size { return false }
        var diff: UInt8 = 0
        for i in 0..<a.size {
            diff |= UInt8(bitPattern: a.get(index: i)) ^ UInt8(bitPattern: b.get(index: i))
        }
        return diff == 0
    }

    public func gzipCompress(data: KotlinByteArray) -> KotlinByteArray {
        let input = data.toData()
        var stream = z_stream()
        let initStatus = deflateInit2_(
            &stream,
            Z_DEFAULT_COMPRESSION,
            Z_DEFLATED,
            MAX_WBITS + 16, // gzip wrapper
            8,
            Z_DEFAULT_STRATEGY,
            ZLIB_VERSION,
            Int32(MemoryLayout<z_stream>.size)
        )
        precondition(initStatus == Z_OK, "zlib deflateInit2_ failed: \(initStatus)")
        defer { deflateEnd(&stream) }

        var output = Data(capacity: max(64, input.count / 2))
        let chunkSize = 16_384
        var buffer = [UInt8](repeating: 0, count: chunkSize)

        input.withUnsafeBytes { rawIn in
            stream.next_in = UnsafeMutablePointer(mutating: rawIn.bindMemory(to: Bytef.self).baseAddress)
            stream.avail_in = uInt(input.count)

            repeat {
                let produced = buffer.withUnsafeMutableBufferPointer { outBuf -> Int in
                    stream.next_out = outBuf.baseAddress
                    stream.avail_out = uInt(chunkSize)
                    let status = deflate(&stream, Z_FINISH)
                    precondition(status == Z_OK || status == Z_STREAM_END, "zlib deflate failed: \(status)")
                    return chunkSize - Int(stream.avail_out)
                }
                if produced > 0 { output.append(contentsOf: buffer.prefix(produced)) }
            } while stream.avail_out == 0
        }
        return output.toKotlinByteArray()
    }

    public func gzipDecompress(compressed: KotlinByteArray, maxBytes: Int32) -> KotlinByteArray {
        let input = compressed.toData()
        var stream = z_stream()
        let initStatus = inflateInit2_(
            &stream,
            MAX_WBITS + 16, // gzip wrapper
            ZLIB_VERSION,
            Int32(MemoryLayout<z_stream>.size)
        )
        precondition(initStatus == Z_OK, "zlib inflateInit2_ failed: \(initStatus)")
        defer { inflateEnd(&stream) }

        var output = Data()
        let chunkSize = 16_384
        var buffer = [UInt8](repeating: 0, count: chunkSize)
        var status: Int32 = Z_OK

        input.withUnsafeBytes { rawIn in
            stream.next_in = UnsafeMutablePointer(mutating: rawIn.bindMemory(to: Bytef.self).baseAddress)
            stream.avail_in = uInt(input.count)

            while status == Z_OK {
                let produced = buffer.withUnsafeMutableBufferPointer { outBuf -> Int in
                    stream.next_out = outBuf.baseAddress
                    stream.avail_out = uInt(chunkSize)
                    status = inflate(&stream, Z_NO_FLUSH)
                    return chunkSize - Int(stream.avail_out)
                }
                if output.count + produced > Int(maxBytes) {
                    NSException(
                        name: NSExceptionName("WhimSafeZipLimitException"),
                        reason: "Decompressed payload exceeds \(maxBytes) byte limit.",
                        userInfo: nil
                    ).raise()
                }
                if produced > 0 { output.append(contentsOf: buffer.prefix(produced)) }
            }
        }
        precondition(status == Z_STREAM_END, "zlib inflate failed with status \(status)")
        return output.toKotlinByteArray()
    }
}

private extension KotlinByteArray {
    func toData() -> Data {
        var bytes = [UInt8](repeating: 0, count: Int(size))
        for i in 0..<size {
            bytes[Int(i)] = UInt8(bitPattern: get(index: i))
        }
        return Data(bytes)
    }
}

private extension Data {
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

private extension KotlinCharArray {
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
