package queue

import chisel3._
import chisel3.util._
import _root_.circt.stage.ChiselStage
import arbiter.{AXI4BundleAR, AXI4Params}

/**
 * 保存 AXI4 AR（读地址）通道信号的 FIFO 队列
 *
 * 直接复用 arbiter 包中定义的 AXI4BundleAR，并基于 chisel3.util.Queue 实现：
 * - entries：队列深度（默认 8）
 * - pipe   ：满时是否允许同拍出入队（true 时 deq.ready 到 enq.ready 存在组合路径）
 * - flow   ：空时是否零拍直通（true 时 enq.valid 到 deq.valid 存在组合路径）
 * - 默认 pipe = false, flow = false，可作为 AXI4 AR 通道的时序隔离缓冲（Timing Slice）
 */
class AXI4ARQueue(
  val params:  AXI4Params = AXI4Params(),
  val entries: Int        = 8,
  val pipe:    Boolean    = false,
  val flow:    Boolean    = false
) extends Module {
  require(entries >= 1, "entries must be >= 1")

  val io = IO(new Bundle {
    val enq   = Flipped(Decoupled(new AXI4BundleAR(params)))
    val deq   = Decoupled(new AXI4BundleAR(params))
    val count = Output(UInt(log2Ceil(entries + 1).W))
  })

  val q = Module(new Queue(new AXI4BundleAR(params), entries = entries, pipe = pipe, flow = flow))
  q.io.enq <> io.enq
  io.deq   <> q.io.deq
  io.count := q.io.count
}

object AXI4ARQueue extends App {
  ChiselStage.emitSystemVerilogFile(
    new AXI4ARQueue(
      params  = AXI4Params(addrBits = 32, dataBits = 64, idBits = 4),
      entries = 8,
      pipe    = false,
      flow    = false
    ),
    args = Array("--target-dir", "gen") ++ args,
    firtoolOpts = Array(
      "-disable-all-randomization",
      "-strip-debug-info",
      "-default-layer-specialization=enable"
    )
  )
}
