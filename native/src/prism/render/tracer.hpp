#pragma once

// Which of the two tracers draws the world.
//
// Radiante PT traces with ray tracing pipelines. Radiante Flux (docs/dev/flux.md) is made of small compute passes that
// trace for themselves with ray queries: a device without pipelines has no other, and on any other the player chooses.
// That is a different question from whether the device is a phone, which decides what is held down for heat and memory
// (gpu::Device::mobile()).
namespace tracer {

// Whether the device can run Flux: ray queries, and as many descriptor sets at once as its passes bind.
bool fluxAvailable();
// Whether the world is drawn by Flux now. Always so on a device without ray tracing pipelines.
bool flux();
// Chosen when the world pipeline is built, under the frame lock, before its modules are.
void choose(bool flux);

} // namespace tracer
