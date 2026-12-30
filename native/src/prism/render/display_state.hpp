#pragma once

// What the operating system says of a display. In a file of its own for the Windows headers it takes.
namespace display_state {

// Whether the display with this point of the desktop is in HDR: 1 yes, 0 no, -1 where that cannot be told.
int hdr(int x, int y);

} // namespace display_state
