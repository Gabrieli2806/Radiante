// onDeepStack gives a call room its caller does not have. The caller here has the stack Java gives its threads on
// Linux, and the call uses as much as libnvidia-ngx.so.1 does (#75): made directly, it ends the process.
#include "prism/util/deep_stack.hpp"

#include <cstdio>
#include <stdexcept>

namespace {

int failures = 0;

void expect(bool condition, const char *what) {
    if (condition) return;
    std::fprintf(stderr, "FAILED: %s\n", what);
    ++failures;
}

int useAMebibyte(int seed) {
    volatile char buffer[1 << 20];
    for (std::size_t i = 0; i < sizeof(buffer); i += 1024) buffer[i] = static_cast<char>(seed);
    return buffer[0] + buffer[sizeof(buffer) - 1024];
}

void checks() {
    int calls = 0;
#if defined(__linux__) && !defined(__ANDROID__)
    expect(prism::onDeepStack(-1, [&] {
               ++calls;
               return useAMebibyte(21);
           }) == 42,
           "a call that needs a mebibyte of stack returns its result");
#else
    expect(prism::onDeepStack(-1, [&] {
               ++calls;
               return 42;
           }) == 42,
           "the call's result is returned");
#endif
    expect(calls == 1, "the call is made once");

    bool caught = false;
    try {
        prism::onDeepStack(0, []() -> int { throw std::runtime_error("thrown inside"); });
    } catch (const std::runtime_error &) { caught = true; }
    expect(caught, "what the call throws reaches the caller");
}

} // namespace

int main() {
#if defined(__linux__) && !defined(__ANDROID__)
    pthread_attr_t attributes;
    pthread_attr_init(&attributes);
    pthread_attr_setstacksize(&attributes, std::size_t{1} << 20);
    pthread_t caller{};
    const bool started = pthread_create(
                             &caller, &attributes,
                             [](void *) -> void * {
                                 checks();
                                 return nullptr;
                             },
                             nullptr) == 0;
    pthread_attr_destroy(&attributes);
    expect(started, "the caller's thread starts");
    if (started) pthread_join(caller, nullptr);
#else
    checks();
#endif
    if (failures == 0) std::puts("deep_stack_test: ok");
    return failures == 0 ? 0 : 1;
}
