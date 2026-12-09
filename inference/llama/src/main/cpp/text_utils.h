// Small, dependency-free helpers shared by engine_core.cpp and the host tests.
#pragma once
#include <cstddef>
#include <string>

namespace myai {

// Returns how many leading bytes of s form complete UTF-8 sequences, so that a token boundary that
// falls inside a multi-byte character (common for Urdu script and emoji) is held back until the
// remaining bytes arrive. Malformed input is flushed rather than held forever.
inline size_t utf8_complete_prefix(const std::string &s) {
    const size_t n = s.size();
    if (n == 0) return 0;
    size_t i = n;
    int back = 0;
    while (i > 0 && back < 4) {
        const unsigned char c = static_cast<unsigned char>(s[i - 1]);
        back++;
        i--;
        if ((c & 0xC0) != 0x80) {  // ASCII or a lead byte
            const int need = (c >= 0xF0) ? 4 : (c >= 0xE0) ? 3 : (c >= 0xC0) ? 2 : 1;
            return (back >= need) ? n : i;
        }
    }
    return n;  // only continuation bytes: malformed, flush everything
}

}  // namespace myai
