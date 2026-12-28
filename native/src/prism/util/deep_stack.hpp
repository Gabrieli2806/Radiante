#pragma once

#include <cstddef>
#include <exception>
#include <memory>
#include <type_traits>

#if defined(__linux__) && !defined(__ANDROID__)
#include <pthread.h>
#endif

namespace prism {

// Runs a library's call with room on the stack for it, and returns what it returned.
//
// NVIDIA's libnvidia-ngx.so.1 copies the DLSS library it is about to load through a buffer of one mebibyte on the
// stack. That is all the stack Java gives its threads on Linux, the game's own included, so the call ran off its end
// and took the process with it, without a report (#75). There the call is made on a thread of its own with a stack that
// is large enough, and waited for: to the caller it is an ordinary call, and nothing else runs beside it.
//
// `failed` is returned when that thread cannot be made. Elsewhere the call is made directly.
template <typename Call>
auto onDeepStack(std::invoke_result_t<Call &> failed, Call &&call) -> std::invoke_result_t<Call &> {
#if defined(__linux__) && !defined(__ANDROID__)
    constexpr std::size_t kStackSize = std::size_t{16} << 20;

    struct Work {
        std::remove_reference_t<Call> *call;
        std::invoke_result_t<Call &> result;
        std::exception_ptr thrown;
    } work{std::addressof(call), failed, nullptr};

    pthread_attr_t attributes;
    if (pthread_attr_init(&attributes) != 0) return failed;
    pthread_t thread{};
    const bool started =
        pthread_attr_setstacksize(&attributes, kStackSize) == 0 &&
        pthread_create(
            &thread, &attributes,
            [](void *argument) -> void * {
                auto &mine = *static_cast<Work *>(argument);
                try {
                    mine.result = (*mine.call)();
                } catch (...) { mine.thrown = std::current_exception(); }
                return nullptr;
            },
            &work) == 0;
    pthread_attr_destroy(&attributes);
    if (!started) return failed;
    pthread_join(thread, nullptr);
    if (work.thrown) std::rethrow_exception(work.thrown);
    return work.result;
#else
    return call();
#endif
}

} // namespace prism
