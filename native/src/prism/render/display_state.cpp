#include "prism/render/display_state.hpp"

#ifdef _WIN32

#    ifndef WIN32_LEAN_AND_MEAN
#        define WIN32_LEAN_AND_MEAN
#    endif
#    ifndef NOMINMAX
#        define NOMINMAX
#    endif
#    include <windows.h>

#    include <dxgi1_6.h>
#    include <wrl/client.h>

#    pragma comment(lib, "dxgi.lib")

namespace display_state {

int hdr(int x, int y) {
    using Microsoft::WRL::ComPtr;
    const HMONITOR monitor = MonitorFromPoint({x, y}, MONITOR_DEFAULTTONEAREST);
    // A factory made earlier goes on telling the state of its time: a new one each time it is asked.
    ComPtr<IDXGIFactory1> factory;
    if (monitor == nullptr || FAILED(CreateDXGIFactory1(IID_PPV_ARGS(&factory)))) return -1;
    ComPtr<IDXGIAdapter1> adapter;
    for (UINT i = 0; SUCCEEDED(factory->EnumAdapters1(i, &adapter)); i++) {
        ComPtr<IDXGIOutput> output;
        for (UINT j = 0; SUCCEEDED(adapter->EnumOutputs(j, &output)); j++) {
            ComPtr<IDXGIOutput6> output6;
            DXGI_OUTPUT_DESC1 desc{};
            if (FAILED(output.As(&output6)) || FAILED(output6->GetDesc1(&desc)) || desc.Monitor != monitor) continue;
            return desc.ColorSpace == DXGI_COLOR_SPACE_RGB_FULL_G2084_NONE_P2020 ? 1 : 0;
        }
    }
    return -1;
}

} // namespace display_state

#else

namespace display_state {

int hdr(int, int) {
    return -1;
}

} // namespace display_state

#endif
