#pragma once

#include <volk.h>

// The part of the render size images a frame is traced in. They are made once, as large as the player's settings ask for;
// with Automatic Resolution a frame may use less of them, from their first corner on, and the upscaler is told how much. So
// the size follows what the GPU manages without anything being built again, which stopped the game for a second.
//
// Everything here is called by the thread that records the frames, but the settings.
namespace traced_size {

// A pipeline is being built: until its upscaler says otherwise the size does not move.
void reset();
// The upscaler of the new pipeline takes any size from least to the whole of its input.
void allow(VkExtent2D least);

// The player's: how many frames a second are wanted (0: always the whole size), and the smallest share of the width and
// height that may be used. fixedPercent is a development aid: that share and no other, 0 for none.
void setWanted(uint32_t framesPerSecond, uint32_t leastPercent, uint32_t fixedPercent);

// At the start of a frame's passes: how much of images this large it is traced in.
VkExtent2D begin(VkExtent2D whole);
// The same for the passes after, and what it is a part of.
VkExtent2D now();
// The share of the width and height the last frame was traced at, for the F3 screen.
uint32_t percent();

} // namespace traced_size
