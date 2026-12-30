// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <sstream>
#include <string>
#include <vector>

namespace arbiter {

enum class ExportAudioFormat : int {
    Wav16 = 0,
    Wav24 = 1,
    Wav32Float = 2,
    Flac16 = 3,
    Flac24 = 4,
    Mp3 = 5,
    M4a = 6
};

struct ExportAttributionMetadata {
    std::string version = "1.7.0-export";
    std::string author = "SniperOfTDM";
    std::string software = "ArbitalStar 1.7.0-export";
    std::string comment = "Rendered with ArbitalStar — 1.7.0-export — SniperOfTDM";
    std::string description = "Rendered with ArbitalStar — 1.7.0-export — SniperOfTDM";
    std::string encoder = "ArbitalStar spatial engine";

    static ExportAttributionMetadata makeDefault(const std::string& ver = "1.7.0-export",
                                                 const std::string& auth = "SniperOfTDM") {
        ExportAttributionMetadata m;
        m.version = ver.empty() ? "1.7.0-export" : ver;
        m.author = auth.empty() ? "SniperOfTDM" : auth;
        m.software = "ArbitalStar " + m.version;
        m.comment = "Rendered with ArbitalStar — " + m.version + " — " + m.author;
        m.description = m.comment;
        m.encoder = "ArbitalStar spatial engine";
        return m;
    }
};

struct DecodedAudioBuffer {
    int sampleRate = 48000;
    int channels = 2;
    std::vector<float> samples; // interleaved
    size_t frameCount() const { return channels > 0 ? samples.size() / static_cast<size_t>(channels) : 0; }
};

class AudioFileIO {
public:
    static bool readWavFile(const std::string& path, DecodedAudioBuffer& out) {
        std::ifstream f(path, std::ios::binary);
        if (!f.is_open()) return false;

        char riff[4];
        uint32_t riffSize = 0;
        char wave[4];
        f.read(riff, 4);
        f.read(reinterpret_cast<char*>(&riffSize), 4);
        f.read(wave, 4);
        if (!f || std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(wave, "WAVE", 4) != 0) {
            return false;
        }

        uint16_t audioFormat = 0;
        uint16_t numChannels = 0;
        uint32_t sampleRate = 0;
        uint16_t bitsPerSample = 0;
        bool hasFmt = false;
        bool hasData = false;
        std::vector<uint8_t> rawData;

        while (f && f.peek() != EOF) {
            char id[4];
            uint32_t chunkSize = 0;
            f.read(id, 4);
            f.read(reinterpret_cast<char*>(&chunkSize), 4);
            if (!f) break;

            if (std::memcmp(id, "fmt ", 4) == 0 && chunkSize >= 16) {
                std::vector<uint8_t> fmtBuf(chunkSize);
                f.read(reinterpret_cast<char*>(fmtBuf.data()), chunkSize);
                std::memcpy(&audioFormat, fmtBuf.data() + 0, 2);
                std::memcpy(&numChannels, fmtBuf.data() + 2, 2);
                std::memcpy(&sampleRate, fmtBuf.data() + 4, 4);
                std::memcpy(&bitsPerSample, fmtBuf.data() + 14, 2);
                if (audioFormat == 0xFFFE && chunkSize >= 40) {
                    // WAVE_FORMAT_EXTENSIBLE: check subformat GUID prefix (1=PCM, 3=IEEE float)
                    uint16_t subFmt = 0;
                    std::memcpy(&subFmt, fmtBuf.data() + 24, 2);
                    audioFormat = subFmt;
                }
                hasFmt = true;
            } else if (std::memcmp(id, "data", 4) == 0) {
                rawData.resize(chunkSize);
                if (chunkSize > 0) {
                    f.read(reinterpret_cast<char*>(rawData.data()), chunkSize);
                }
                hasData = true;
            } else {
                f.seekg(static_cast<std::streamoff>(chunkSize), std::ios::cur);
            }
            if (chunkSize & 1u) {
                f.seekg(1, std::ios::cur);
            }
        }

        if (!hasFmt || !hasData || numChannels == 0 || sampleRate == 0) return false;
        out.sampleRate = static_cast<int>(sampleRate);
        out.channels = static_cast<int>(numChannels);

        const size_t bytesPerSample = bitsPerSample / 8;
        if (bytesPerSample == 0) return false;
        const size_t totalSamples = rawData.size() / bytesPerSample;
        out.samples.resize(totalSamples);

        if (audioFormat == 1 && bitsPerSample == 16) {
            for (size_t i = 0; i < totalSamples; ++i) {
                int16_t v = 0;
                std::memcpy(&v, rawData.data() + i * 2, 2);
                out.samples[i] = static_cast<float>(v) / 32768.0f;
            }
        } else if (audioFormat == 1 && bitsPerSample == 24) {
            for (size_t i = 0; i < totalSamples; ++i) {
                const uint8_t* p = rawData.data() + i * 3;
                int32_t v = (static_cast<int32_t>(p[0])) |
                            (static_cast<int32_t>(p[1]) << 8) |
                            (static_cast<int32_t>(p[2]) << 16);
                if (v & 0x800000) v |= ~0xFFFFFF;
                out.samples[i] = static_cast<float>(v) / 8388608.0f;
            }
        } else if (audioFormat == 3 && bitsPerSample == 32) {
            for (size_t i = 0; i < totalSamples; ++i) {
                float v = 0.0f;
                std::memcpy(&v, rawData.data() + i * 4, 4);
                out.samples[i] = std::isfinite(v) ? v : 0.0f;
            }
        } else {
            return false;
        }
        return true;
    }

    static bool writeWavFile(const std::string& path,
                             const float* interleaved,
                             size_t numFrames,
                             int sampleRate,
                             int numChannels,
                             ExportAudioFormat format,
                             const ExportAttributionMetadata& meta) {
        if (numChannels <= 0 || sampleRate <= 0) return false;
        const bool isFloat = (format == ExportAudioFormat::Wav32Float);
        const uint16_t bitsPerSample = (format == ExportAudioFormat::Wav24) ? 24 : (isFloat ? 32 : 16);
        const uint16_t audioFormat = isFloat ? 3 : 1;
        const uint16_t blockAlign = static_cast<uint16_t>(numChannels * (bitsPerSample / 8));
        const uint32_t byteRate = static_cast<uint32_t>(sampleRate) * blockAlign;
        const uint32_t dataBytes = static_cast<uint32_t>(numFrames * blockAlign);

        // Build RIFF LIST/INFO metadata chunk
        std::vector<uint8_t> infoBody;
        auto appendInfoSub = [&](const char tag[4], const std::string& val) {
            infoBody.insert(infoBody.end(), tag, tag + 4);
            const uint32_t len = static_cast<uint32_t>(val.size() + 1); // null-terminated
            appendLe32(infoBody, len);
            infoBody.insert(infoBody.end(), val.begin(), val.end());
            infoBody.push_back(0);
            if (len & 1u) infoBody.push_back(0);
        };
        infoBody.insert(infoBody.end(), {'I', 'N', 'F', 'O'});
        appendInfoSub("ISFT", meta.software);
        appendInfoSub("ICMT", meta.comment);
        appendInfoSub("DESC", meta.description);
        appendInfoSub("ITCH", meta.encoder);
        appendInfoSub("IART", meta.author);

        const uint32_t listChunkTotal = 8u + static_cast<uint32_t>(infoBody.size());
        const uint32_t dataPad = (dataBytes & 1u);
        const uint32_t riffSize = 4u + (8u + 16u) + (8u + dataBytes + dataPad) + listChunkTotal;

        std::ofstream out(path, std::ios::binary | std::ios::trunc);
        if (!out.is_open()) return false;

        out.write("RIFF", 4);
        writeLe32(out, riffSize);
        out.write("WAVE", 4);

        // fmt chunk
        out.write("fmt ", 4);
        writeLe32(out, 16u);
        writeLe16(out, audioFormat);
        writeLe16(out, static_cast<uint16_t>(numChannels));
        writeLe32(out, static_cast<uint32_t>(sampleRate));
        writeLe32(out, byteRate);
        writeLe16(out, blockAlign);
        writeLe16(out, bitsPerSample);

        // data chunk
        out.write("data", 4);
        writeLe32(out, dataBytes);

        const size_t totalSamples = numFrames * static_cast<size_t>(numChannels);
        if (totalSamples > 0 && interleaved != nullptr) {
            if (isFloat) {
                out.write(reinterpret_cast<const char*>(interleaved), static_cast<std::streamsize>(totalSamples * 4));
            } else if (bitsPerSample == 24) {
                std::vector<uint8_t> tmp(totalSamples * 3);
                for (size_t i = 0; i < totalSamples; ++i) {
                    const float s = std::clamp(std::isfinite(interleaved[i]) ? interleaved[i] : 0.0f, -1.0f, 1.0f);
                    int32_t v = static_cast<int32_t>(std::llround(static_cast<double>(s) * 8388607.0));
                    v = std::clamp(v, -8388608, 8388607);
                    tmp[i * 3 + 0] = static_cast<uint8_t>(v & 0xFF);
                    tmp[i * 3 + 1] = static_cast<uint8_t>((v >> 8) & 0xFF);
                    tmp[i * 3 + 2] = static_cast<uint8_t>((v >> 16) & 0xFF);
                }
                out.write(reinterpret_cast<const char*>(tmp.data()), static_cast<std::streamsize>(tmp.size()));
            } else {
                std::vector<int16_t> tmp(totalSamples);
                for (size_t i = 0; i < totalSamples; ++i) {
                    const float s = std::clamp(std::isfinite(interleaved[i]) ? interleaved[i] : 0.0f, -1.0f, 1.0f);
                    int32_t v = static_cast<int32_t>(std::llround(static_cast<double>(s) * 32767.0));
                    tmp[i] = static_cast<int16_t>(std::clamp(v, -32768, 32767));
                }
                out.write(reinterpret_cast<const char*>(tmp.data()), static_cast<std::streamsize>(tmp.size() * 2));
            }
        }
        if (dataPad) {
            const char zero = 0;
            out.write(&zero, 1);
        }

        // LIST / INFO chunk
        out.write("LIST", 4);
        writeLe32(out, static_cast<uint32_t>(infoBody.size()));
        out.write(reinterpret_cast<const char*>(infoBody.data()), static_cast<std::streamsize>(infoBody.size()));
        return out.good();
    }

    /**
     * Zero-dependency RFC 9639 compliant lossless FLAC writer (16-bit or 24-bit PCM, verbatim subframes)
     * with STREAMINFO + VORBIS_COMMENT metadata block stamping SOFTWARE, COMMENT, DESCRIPTION, ENCODER.
     */
    static bool writeFlacFile(const std::string& path,
                              const float* interleaved,
                              size_t numFrames,
                              int sampleRate,
                              int numChannels,
                              int bitsPerSample,
                              const ExportAttributionMetadata& meta) {
        if (numChannels <= 0 || numChannels > 2 || sampleRate <= 0) return false;
        const int bps = (bitsPerSample == 24) ? 24 : 16;
        constexpr uint32_t kBlockSize = 4096;

        std::ofstream out(path, std::ios::binary | std::ios::trunc);
        if (!out.is_open()) return false;

        // Magic "fLaC"
        out.write("fLaC", 4);

        // Metadata block 0: STREAMINFO (type 0, not last, length 34)
        uint8_t streamInfoHdr[4] = {0x00, 0x00, 0x00, 34};
        out.write(reinterpret_cast<const char*>(streamInfoHdr), 4);
        uint8_t si[34]{};
        const uint16_t minBlk = static_cast<uint16_t>(std::min<size_t>(kBlockSize, std::max<size_t>(16, numFrames)));
        const uint16_t maxBlk = static_cast<uint16_t>(kBlockSize);
        si[0] = static_cast<uint8_t>((minBlk >> 8) & 0xFF);
        si[1] = static_cast<uint8_t>(minBlk & 0xFF);
        si[2] = static_cast<uint8_t>((maxBlk >> 8) & 0xFF);
        si[3] = static_cast<uint8_t>(maxBlk & 0xFF);
        // bytes 4..9: min/max frame size = 0 (unknown)
        // bytes 10..17: 20-bit sampleRate | 3-bit (ch-1) | 5-bit (bps-1) | 36-bit totalSamples
        const uint64_t sr20 = static_cast<uint64_t>(sampleRate) & 0xFFFFFu;
        const uint64_t ch3 = static_cast<uint64_t>(numChannels - 1) & 0x7u;
        const uint64_t bps5 = static_cast<uint64_t>(bps - 1) & 0x1Fu;
        const uint64_t tot36 = static_cast<uint64_t>(numFrames) & 0xFFFFFFFFFULL;
        const uint64_t packed = (sr20 << 44) | (ch3 << 41) | (bps5 << 36) | tot36;
        for (int i = 0; i < 8; ++i) {
            si[10 + i] = static_cast<uint8_t>((packed >> (56 - i * 8)) & 0xFFu);
        }
        // bytes 18..33: MD5 (0 = unset, legal per RFC 9639)
        out.write(reinterpret_cast<const char*>(si), 34);

        // Metadata block 1: VORBIS_COMMENT (type 4, last = 0x84)
        std::vector<uint8_t> vc;
        auto appendVcString = [&](const std::string& s) {
            appendLe32(vc, static_cast<uint32_t>(s.size()));
            vc.insert(vc.end(), s.begin(), s.end());
        };
        appendVcString(meta.encoder);
        std::vector<std::string> comments = {
            "SOFTWARE=" + meta.software,
            "COMMENT=" + meta.comment,
            "DESCRIPTION=" + meta.description,
            "ENCODER=" + meta.encoder,
            "AUTHOR=" + meta.author
        };
        appendLe32(vc, static_cast<uint32_t>(comments.size()));
        for (const auto& c : comments) appendVcString(c);

        const uint32_t vcLen = static_cast<uint32_t>(vc.size());
        uint8_t vcHdr[4] = {
            0x84,
            static_cast<uint8_t>((vcLen >> 16) & 0xFF),
            static_cast<uint8_t>((vcLen >> 8) & 0xFF),
            static_cast<uint8_t>(vcLen & 0xFF)
        };
        out.write(reinterpret_cast<const char*>(vcHdr), 4);
        out.write(reinterpret_cast<const char*>(vc.data()), static_cast<std::streamsize>(vc.size()));

        // Encode audio frames (verbatim lossless subframes with valid CRC-8 header & CRC-16 footer)
        uint32_t frameNumber = 0;
        size_t offset = 0;
        while (offset < numFrames) {
            const uint32_t bs = static_cast<uint32_t>(std::min<size_t>(kBlockSize, numFrames - offset));
            std::vector<uint8_t> frame;
            frame.reserve(bs * static_cast<size_t>(numChannels) * (bps / 8) + 32);

            // Sync code 0xFFF8 (fixed blocksize)
            frame.push_back(0xFF);
            frame.push_back(0xF8);

            // Block size code (4 bits) + sample rate code (4 bits)
            uint8_t bsCode = 0x07; // 16-bit (bs - 1) at end of header
            if (bs == 4096) bsCode = 0x0C;
            uint8_t srCode = 0x00; // get from STREAMINFO
            if (sampleRate == 44100) srCode = 0x09;
            else if (sampleRate == 48000) srCode = 0x0A;
            else if (sampleRate == 96000) srCode = 0x0B;
            frame.push_back(static_cast<uint8_t>((bsCode << 4) | srCode));

            // Channel assignment (0=mono, 1=independent stereo) + sample size (4=16-bit, 6=24-bit)
            const uint8_t chCode = (numChannels == 2) ? 0x01 : 0x00;
            const uint8_t ssCode = (bps == 24) ? 0x06 : 0x04;
            frame.push_back(static_cast<uint8_t>((chCode << 4) | (ssCode << 1)));

            // UTF-8 coded frame number
            appendFlacUtf8(frame, frameNumber++);

            if (bsCode == 0x07) {
                const uint16_t bsm1 = static_cast<uint16_t>(bs - 1);
                frame.push_back(static_cast<uint8_t>((bsm1 >> 8) & 0xFF));
                frame.push_back(static_cast<uint8_t>(bsm1 & 0xFF));
            }

            // Header CRC-8 (polynomial 0x07)
            frame.push_back(crc8(frame.data(), frame.size()));

            // Subframes: type = VERBATIM (header byte = 0x02: 0 + 000001 + 0)
            for (int ch = 0; ch < numChannels; ++ch) {
                frame.push_back(0x02);
                for (uint32_t i = 0; i < bs; ++i) {
                    const float raw = (interleaved != nullptr)
                        ? interleaved[(offset + i) * static_cast<size_t>(numChannels) + static_cast<size_t>(ch)]
                        : 0.0f;
                    const float s = std::clamp(std::isfinite(raw) ? raw : 0.0f, -1.0f, 1.0f);
                    if (bps == 24) {
                        int32_t v = static_cast<int32_t>(std::llround(static_cast<double>(s) * 8388607.0));
                        v = std::clamp(v, -8388608, 8388607);
                        frame.push_back(static_cast<uint8_t>((v >> 16) & 0xFF));
                        frame.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
                        frame.push_back(static_cast<uint8_t>(v & 0xFF));
                    } else {
                        int32_t v = static_cast<int32_t>(std::llround(static_cast<double>(s) * 32767.0));
                        v = std::clamp(v, -32768, 32767);
                        frame.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
                        frame.push_back(static_cast<uint8_t>(v & 0xFF));
                    }
                }
            }

            // Footer CRC-16 (polynomial 0x8005)
            const uint16_t c16 = crc16(frame.data(), frame.size());
            frame.push_back(static_cast<uint8_t>((c16 >> 8) & 0xFF));
            frame.push_back(static_cast<uint8_t>(c16 & 0xFF));

            out.write(reinterpret_cast<const char*>(frame.data()), static_cast<std::streamsize>(frame.size()));
            offset += bs;
        }
        return out.good();
    }

    static bool writeTextFile(const std::string& path, const std::string& text) {
        std::ofstream out(path, std::ios::binary | std::ios::trunc);
        if (!out.is_open()) return false;
        out.write(text.data(), static_cast<std::streamsize>(text.size()));
        return out.good();
    }

private:
    static void appendLe32(std::vector<uint8_t>& dst, uint32_t v) {
        dst.push_back(static_cast<uint8_t>(v & 0xFF));
        dst.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
        dst.push_back(static_cast<uint8_t>((v >> 16) & 0xFF));
        dst.push_back(static_cast<uint8_t>((v >> 24) & 0xFF));
    }

    static void writeLe16(std::ofstream& out, uint16_t v) {
        uint8_t b[2] = {static_cast<uint8_t>(v & 0xFF), static_cast<uint8_t>((v >> 8) & 0xFF)};
        out.write(reinterpret_cast<const char*>(b), 2);
    }

    static void writeLe32(std::ofstream& out, uint32_t v) {
        uint8_t b[4] = {
            static_cast<uint8_t>(v & 0xFF),
            static_cast<uint8_t>((v >> 8) & 0xFF),
            static_cast<uint8_t>((v >> 16) & 0xFF),
            static_cast<uint8_t>((v >> 24) & 0xFF)
        };
        out.write(reinterpret_cast<const char*>(b), 4);
    }

    static void appendFlacUtf8(std::vector<uint8_t>& dst, uint32_t v) {
        if (v < 0x80u) {
            dst.push_back(static_cast<uint8_t>(v));
        } else if (v < 0x800u) {
            dst.push_back(static_cast<uint8_t>(0xC0u | (v >> 6)));
            dst.push_back(static_cast<uint8_t>(0x80u | (v & 0x3Fu)));
        } else if (v < 0x10000u) {
            dst.push_back(static_cast<uint8_t>(0xE0u | (v >> 12)));
            dst.push_back(static_cast<uint8_t>(0x80u | ((v >> 6) & 0x3Fu)));
            dst.push_back(static_cast<uint8_t>(0x80u | (v & 0x3Fu)));
        } else {
            dst.push_back(static_cast<uint8_t>(0xF0u | (v >> 18)));
            dst.push_back(static_cast<uint8_t>(0x80u | ((v >> 12) & 0x3Fu)));
            dst.push_back(static_cast<uint8_t>(0x80u | ((v >> 6) & 0x3Fu)));
            dst.push_back(static_cast<uint8_t>(0x80u | (v & 0x3Fu)));
        }
    }

    static uint8_t crc8(const uint8_t* data, size_t len) {
        uint8_t crc = 0;
        for (size_t i = 0; i < len; ++i) {
            crc ^= data[i];
            for (int b = 0; b < 8; ++b) {
                crc = (crc & 0x80u) ? static_cast<uint8_t>((crc << 1) ^ 0x07u) : static_cast<uint8_t>(crc << 1);
            }
        }
        return crc;
    }

    static uint16_t crc16(const uint8_t* data, size_t len) {
        uint16_t crc = 0;
        for (size_t i = 0; i < len; ++i) {
            crc ^= static_cast<uint16_t>(data[i]) << 8;
            for (int b = 0; b < 8; ++b) {
                crc = (crc & 0x8000u) ? static_cast<uint16_t>((crc << 1) ^ 0x8005u) : static_cast<uint16_t>(crc << 1);
            }
        }
        return crc;
    }
};

} // namespace arbiter
