<template>
  <div class="page order-detail-page">
    <van-nav-bar title="订单详情" left-arrow fixed placeholder safe-area-inset-top @click-left="router.back()" />

    <div v-if="loading" class="container loading-wrap">
      <div class="skeleton line-lg"></div>
      <div class="skeleton line"></div>
      <div class="skeleton line short"></div>
    </div>

    <div v-else-if="!order" class="container">
      <div class="card empty-wrap">
        <EmptyState :text="loadError || '订单不存在或无权查看'" icon="🧾">
          <van-button size="small" round type="primary" @click="load">重新加载</van-button>
          <van-button size="small" round plain type="primary" @click="router.push('/orders')">返回订单</van-button>
        </EmptyState>
      </div>
    </div>

    <template v-else>
      <div class="container">
        <section class="status-hero" :class="statusTone">
          <van-icon :name="statusIcon" size="26" />
          <div class="status-main">
            <h1>{{ orderStatusText(order.status, order.closeType) }}</h1>
            <p>{{ statusDesc }}</p>
          </div>
        </section>

        <!-- 交易进度时间线 -->
        <section class="card timeline-card">
          <h2 class="card-title">交易进度</h2>
          <ol class="timeline">
            <li v-for="(s, i) in progressSteps" :key="i" class="tl-item" :class="s.state">
              <span class="tl-dot" />
              <div class="tl-body">
                <div class="between">
                  <strong>{{ s.title }}</strong>
                  <span v-if="s.time" class="muted">{{ shortDate(s.time) }}</span>
                </div>
                <p v-if="s.desc" class="muted">{{ s.desc }}</p>
              </div>
            </li>
          </ol>
        </section>

        <!-- 买家核销码 -->
        <section v-if="showCode" class="card code-card">
          <p class="code-label">到店核销码</p>
          <div class="code-value">{{ code || '------' }}</div>
          <p v-if="countdown > 0" class="muted code-timer">
            剩余有效时间 <strong>{{ mmss }}</strong>，超时后需卖家重新生成
          </p>
          <p v-else class="muted code-timer">正在获取最新核销码…</p>
          <p v-if="order.meetTime" class="muted code-timer">
            约定时间 {{ fmtTime(order.meetTime) }}，超过约定时间 15 分钟核销码自动失效
          </p>
          <p v-if="codeError" class="code-error">{{ codeError }}</p>
          <van-button size="small" round plain type="primary" :loading="codeLoading" @click="loadCode">
            刷新验证码
          </van-button>
          <p class="muted code-tip">
            请到「{{ point?.name || '自提点' }}」向卖家出示，卖家核销并上传签到照后订单完成。
          </p>
        </section>

        <!-- 买家签到 -->
        <section v-if="isBuyer && ['WAIT_VERIFY', 'WAIT_CONFIRM'].includes(order.status)" id="sign-card" class="card">
          <div class="between">
            <h2 class="card-title">到场签到</h2>
            <span class="tag" :class="order.buyerSignAt ? 'ok' : 'info'">
              {{ order.buyerSignAt ? '已签到' : '待签到' }}
            </span>
          </div>
          <p class="muted tip-line">
            当面拿到书后上传一张现场照再签到。签到会记录你与约定地点的距离，超过 2 公里无法签到。
          </p>
          <div class="sign-wrap">
            <DemoUploader v-model="signForm.photoUrl" label="现场照片" file-key="buyer-sign" />
          </div>
          <van-button
            block
            round
            type="primary"
            class="submit-btn"
            :loading="signing"
            loading-text="签到中"
            @click="submitBuyerSign"
          >
            {{ order.buyerSignAt ? '重新签到' : '签到' }}
          </van-button>
          <p v-if="order.buyerSignAt" class="muted tip-line">
            已于 {{ fmtTime(order.buyerSignAt) }} 签到<span v-if="order.signDistanceM != null">，距约定地点约 {{ order.signDistanceM }} 米</span>。
          </p>
          <p v-if="order.pickupPlace" class="muted tip-line">约定地点：{{ order.pickupPlace }}</p>
        </section>

        <!-- 卖家核销 -->
        <section v-if="isSeller && order.status === 'WAIT_VERIFY'" id="verify-card" class="card">
          <div class="between">
            <h2 class="card-title">核销订单</h2>
            <span class="tag info">仅卖家可操作</span>
          </div>
          <p class="muted tip-line">向买家索要 6 位核销码，并上传一张当面交付的签到照。</p>
          <van-field
            v-model="verifyForm.code"
            label="核销码"
            maxlength="6"
            type="digit"
            placeholder="请输入买家出示的核销码"
          />
          <div class="sign-wrap">
            <DemoUploader v-model="verifyForm.signPhotoUrl" label="签到照片" file-key="sign" />
          </div>
          <p v-if="!collectDone" class="muted tip-line">买家与卖家都确认货款结清后，才能核销订单。</p>
          <van-button
            block
            round
            type="primary"
            class="submit-btn"
            :disabled="!collectDone"
            :loading="verifying"
            loading-text="核销中"
            @click="submitVerify"
          >
            确认核销
          </van-button>
          <van-button
            block
            round
            plain
            type="primary"
            class="submit-btn"
            :loading="regenerating"
            @click="regenerateCode"
          >
            重新生成核销码
          </van-button>
          <p class="muted tip-line">买家核销码失效或未出示时，由你重新生成，旧码立即作废。</p>
        </section>

        <!-- 货款收款：卖家待核销阶段发起，展示收款码；买卖双方各自确认后核销 -->
        <section v-if="order.status === 'WAIT_VERIFY'" class="card collect-card">
          <div class="between">
            <h2 class="card-title">货款收款</h2>
            <span class="tag" :class="collectDone ? 'ok' : order.collectStartedAt ? 'warn' : 'info'">
              {{ collectDone ? '双方已确认' : order.collectStartedAt ? '待双方确认' : '未发起' }}
            </span>
          </div>
          <p class="muted tip-line">
            货款线下当面结清，平台不代收、也不绑定支付金额（个人收款码无法带金额）。卖家发起后，买家扫码或转账付款，双方各自点确认后才可以核销。
          </p>
          <p class="collect-amount">应付货款 <strong>{{ money(order.amount) }}</strong></p>

          <template v-if="!order.collectStartedAt">
            <van-button
              v-if="isSeller"
              block
              round
              type="primary"
              class="submit-btn"
              :loading="collecting"
              @click="startCollect(sellerPreferredChannel)"
            >
              拉起支付（{{ collectStartLabel }}收款码）
            </van-button>
            <p v-else class="muted tip-line">等待卖家发起收款，发起后这里会出现卖家的收款码。</p>
          </template>
          <template v-else>
            <div class="collect-channel">
              <span class="tag" :class="channelTone">{{ channelLabel }}</span>
              <span class="mono pay-account">{{ currentPayAccount || '卖家未填写账号' }}</span>
            </div>
            <div v-if="isSeller && bothChannels && !order.collectBuyerAt" class="channel-switch">
              <van-button
                v-for="opt in sellerPayAccounts"
                :key="opt.type"
                size="mini"
                round
                :plain="opt.type !== collectChannel"
                :type="opt.type === collectChannel ? 'primary' : 'default'"
                :disabled="collecting"
                @click="startCollect(opt.type)"
              >
                {{ opt.label }}
              </van-button>
            </div>
            <div v-if="currentPayQr" class="collect-qr" @click="previewQr(currentPayQr)">
              <img :src="mediaUrl(currentPayQr)" alt="卖家收款码" />
              <p class="muted">
                <template v-if="isBuyer">
                  长按收款码可识别付款；也可点「去支付」打开{{ channelLabel }}扫一扫，扫卖家手机上的这张收款码。金额 {{ money(order.amount) }}（需自己输入）。
                  <br />
                  <span class="muted-sm">跳不到 App 时：把本页在微信/支付宝里打开即可长按识别，或长按保存图片后用 App「扫一扫 → 相册」识别。</span>
                </template>
                <template v-else>
                  这是你在平台保存的{{ channelLabel }}收款码，买家扫码后请核对金额 {{ money(order.amount) }}
                </template>
              </p>
            </div>
            <p v-else class="muted tip-line">
              卖家没有上传{{ channelLabel }}收款码，请按上面的账号当面转账 {{ money(order.amount) }}。
            </p>
            <div class="collect-actions">
              <van-button
                v-if="onMobileDevice && isBuyer && !collectDone"
                block
                round
                plain
                type="primary"
                class="submit-btn"
                @click="openPayApp"
              >
                去支付（打开{{ channelLabel }}扫一扫）
              </van-button>
              <van-button
                v-if="onMobileDevice && isBuyer && currentPayQr && !collectDone"
                block
                round
                plain
                type="primary"
                class="submit-btn"
                @click="saveQr"
              >
                保存收款码到相册
              </van-button>
              <van-button
                v-if="isBuyer && !order.collectBuyerAt"
                block
                round
                type="primary"
                class="submit-btn"
                :loading="collecting"
                @click="confirmPaid"
              >
                我已付款
              </van-button>
              <van-button
                v-if="isSeller && !order.collectSellerAt"
                block
                round
                type="primary"
                class="submit-btn"
                :loading="collecting"
                @click="confirmPaid"
              >
                我已收到款
              </van-button>
            </div>
            <p class="muted confirm-state">
              买家：{{ order.collectBuyerAt ? '已确认付款' : '未确认' }} · 卖家：{{ order.collectSellerAt ? '已确认收款' : '未确认' }}
            </p>
            <p v-if="!collectDone" class="muted tip-line">双方都确认货款结清后，卖家才能核销订单。</p>

            <van-popup v-model:show="payGuide" position="bottom" round>
              <div class="pay-guide">
                <h3 class="pay-guide-title">没能直接打开{{ channelLabel }}</h3>
                <p class="muted pay-guide-sub">
                  浏览器对跳转 App 的限制各不相同，用下面两步同样能付款：
                </p>
                <ol class="pay-guide-steps">
                  <li>点下面「保存收款码」，把二维码存进手机相册；</li>
                  <li>打开{{ channelLabel }}，点右上角「+」→「扫一扫」；</li>
                  <li>在扫一扫页点右上角「相册」，选刚保存的收款码；</li>
                  <li>核对金额 <strong>{{ money(order.amount) }}</strong> 后付款，回来点「我已付款」。</li>
                </ol>
                <p class="muted pay-guide-sub">
                  如果就在{{ channelLabel }}里打开了本页，直接长按上面的收款码选「识别图中二维码」更快。
                </p>
                <div class="pay-guide-actions">
                  <van-button v-if="currentPayQr" block round plain type="primary" @click="saveQr">
                    保存收款码
                  </van-button>
                  <van-button block round type="primary" @click="payGuide = false">我知道了</van-button>
                </div>
              </div>
            </van-popup>
          </template>
        </section>

        <!-- 确认完成 -->
        <section v-if="order.status === 'WAIT_CONFIRM'" class="card">
          <div class="between">
            <h2 class="card-title">确认完成</h2>
            <span class="tag warn">待双方确认</span>
          </div>
          <p class="muted tip-line">
            卖家已核销。买卖双方都点「确认完成」后订单完成并结算；{{ autoTip }}
          </p>
          <p class="muted confirm-state">
            买家：{{ order.buyerDoneAt ? '已确认' : '未确认' }} · 卖家：{{ order.sellerDoneAt ? '已确认' : '未确认' }}
          </p>
          <van-button
            v-if="!myDone"
            block
            round
            type="primary"
            class="submit-btn"
            :loading="finishingOrder"
            @click="confirmComplete"
          >
            确认完成
          </van-button>
          <p v-else class="muted tip-line">你已确认，等待对方确认。</p>
        </section>

        <!-- 退款卡片 -->
        <section v-if="showRefundCard" class="card refund-card">
          <div class="between">
            <h2 class="card-title">售后退款</h2>
            <span class="tag" :class="refundTone">{{ refundStatusText }}</span>
          </div>
          <p v-if="latestRefund?.amount" class="refund-reason">退款金额：{{ money(latestRefund.amount) }}</p>
          <p v-if="order.refundReason || latestRefund?.reason" class="refund-reason">
            申请原因：{{ latestRefund?.reason || order.refundReason }}
          </p>
          <p v-if="latestRefund?.rejectReason" class="refund-reason reject-reason">
            卖家拒绝原因：{{ latestRefund.rejectReason }}
          </p>

          <div v-if="!refundId && needsRefundId" class="refund-id-fix">
            <p class="muted tip-line">
              订单详情接口未返回退款单号，无法直接操作。可填入申请退款时返回的单号（本机申请会自动记住）。
            </p>
            <div class="refund-id-row">
              <van-field v-model="manualRefundId" type="digit" placeholder="退款单号 refundId" />
              <van-button size="small" round type="primary" @click="saveRefundId">保存</van-button>
            </div>
          </div>

          <div class="refund-actions">
            <template v-if="isSeller && order.status === 'REFUNDING'">
              <van-button size="small" round plain type="danger" :loading="rejecting" @click="openRejectPopup">
                拒绝退款
              </van-button>
              <van-button size="small" round type="primary" :loading="agreeing" @click="agreeRefund">
                同意退款
              </van-button>
            </template>
            <template v-else-if="isBuyer && refundId && ['REFUNDING', 'COMPLETED'].includes(order.status)">
              <van-button size="small" round plain type="danger" :loading="arbitrating" @click="requestArbitration">
                申请平台介入
              </van-button>
            </template>
          </div>
          <p class="muted tip-line">退款由买卖双方线下处理，平台不代收货款；平台介入由管理员裁决。</p>
        </section>

        <!-- 商品 -->
        <section class="card book-card" @click="goListing">
          <div class="thumb">
            <img v-if="cover" :src="cover" :alt="listing?.title" @error="onImgError" />
            <span v-else>{{ (listing?.title || '书').slice(0, 1) }}</span>
          </div>
          <div class="book-main">
            <strong class="clamp-2">{{ listing?.title || '教材信息' }}</strong>
            <p class="muted">
              <span v-if="condition">{{ conditionText(condition) }}</span>
              <span v-if="condition && listing?.dorm"> · </span>
              <span v-if="listing?.dorm">{{ listing.dorm }}</span>
            </p>
          </div>
          <div class="price amount">{{ money(order.amount) }}</div>
        </section>

        <!-- 约见 -->
        <section class="card meet-card">
          <div class="between">
            <h2 class="card-title">约见记录</h2>
            <van-button size="mini" round plain type="primary" @click="openMeetPopup">发起约见</van-button>
          </div>
          <p v-if="!meets.length" class="muted tip-line">还没有约见，和对方约个时间当面交易吧。</p>
          <div v-for="m in meets" :key="m.id" class="meet-item">
            <div class="between">
              <strong>{{ MEET_TYPE[m.meetType] || '约见' }}</strong>
              <span class="tag" :class="meetTone(m.status)">{{ meetStatusText(m.status) }}</span>
            </div>
            <p class="meet-line"><van-icon name="location-o" /> {{ m.place || '地点待定' }}</p>
            <p class="meet-line"><van-icon name="clock-o" /> {{ fmtTime(m.meetTime) }}</p>
            <p v-if="m.remark" class="muted meet-note">{{ m.remark }}</p>
            <div v-if="m.status === 'PROPOSED' && Number(m.proposerId) !== Number(store.userId)" class="meet-actions">
              <van-button size="mini" round plain @click="confirmMeet(m, false)">拒绝</van-button>
              <van-button size="mini" round type="primary" @click="confirmMeet(m, true)">同意约见</van-button>
            </div>
            <p v-else-if="m.status === 'PROPOSED'" class="muted meet-note">等待对方确认</p>
          </div>
          <div v-if="canReportNoShow" class="no-show">
            <van-button size="small" round plain type="danger" :loading="noShowBusy" @click="reportNoShow">
              上报对方爽约
            </van-button>
            <span class="muted tip-line">约定时间 30 分钟后可上报，对方扣 5 信誉分</span>
          </div>
        </section>

        <section class="card">
          <h2 class="card-title">订单信息</h2>
          <div class="rows">
            <div class="row-item">
              <span>订单号</span>
              <span class="val mono">
                {{ order.orderNo }}
                <van-icon name="description" class="copy" @click.stop="copyNo" />
              </span>
            </div>
            <div class="row-item">
              <span>商品金额</span>
              <span class="val">{{ money(order.amount) }}</span>
            </div>
            <div class="row-item">
              <span>平台服务费（卖家付）</span>
              <span class="val">{{ money(order.commission || 0) }} · {{ feeStatusText }}</span>
            </div>
            <div class="row-item">
              <span>自提点</span>
              <span class="val">{{ point?.name || '加载中…' }}</span>
            </div>
            <div v-if="point?.address" class="row-item">
              <span>自提地址</span>
              <span class="val">{{ point.address }}</span>
            </div>
            <div v-if="order.meetPlace" class="row-item">
              <span>约定地点</span>
              <span class="val">{{ order.meetPlace }}</span>
            </div>
            <div v-if="order.meetTime" class="row-item">
              <span>约定时间</span>
              <span class="val">{{ fmtTime(order.meetTime) }}</span>
            </div>
            <div class="row-item">
              <span>下单时间</span>
              <span class="val">{{ shortDate(order.createdAt) }}</span>
            </div>
            <div v-if="order.payChannel" class="row-item">
              <span>支付方式</span>
              <span class="val">{{ order.payChannel }}</span>
            </div>
            <div v-if="order.signAt" class="row-item">
              <span>核销时间</span>
              <span class="val">{{ shortDate(order.signAt) }}</span>
            </div>
            <div v-if="order.remark" class="row-item">
              <span>备注</span>
              <span class="val">{{ order.remark }}</span>
            </div>
          </div>
        </section>

        <!-- 卖家绑定的线下收款账户：只提示建议渠道，不锁定，买家可自由选择 -->
        <section v-if="isBuyer && sellerPayAccounts.length" class="card seller-pay-card">
          <h2 class="card-title">卖家收款方式</h2>
          <p class="muted seller-pay-tip">
            货款线下支付给卖家本人，平台不代收。建议优先用{{ sellerPreferredText || '任一方式' }}，两种都可以，付款时自行选择即可。
          </p>
          <div
            v-for="acc in sellerPayAccounts"
            :key="acc.type"
            class="seller-pay-row"
            :class="{ first: order.sellerPayPreferred === acc.type }"
          >
            <span class="pay-icon" :class="acc.type === 'WECHAT' ? 'wechat' : 'alipay'">
              <van-icon :name="acc.type === 'WECHAT' ? 'wechat' : 'alipay'" size="18" />
            </span>
            <div class="pay-main">
              <strong>{{ acc.label }}</strong>
              <p class="mono">{{ acc.account }}</p>
            </div>
            <span v-if="order.sellerPayPreferred === acc.type" class="pay-tag">建议优先</span>
          </div>
        </section>

        <section v-if="timeline.length" class="card">
          <h2 class="card-title">订单进度</h2>
          <ol class="timeline">
            <li v-for="(t, idx) in timeline" :key="t.label" :class="{ latest: idx === timeline.length - 1 }">
              <span class="dot" />
              <div class="tl-main">
                <strong>{{ t.label }}</strong>
                <p class="muted">{{ shortDate(t.value) }}</p>
              </div>
            </li>
          </ol>
        </section>

        <div v-if="(isBuyer || isSeller) && order.listingId" class="contact-row">
          <van-button size="small" round plain icon="chat-o" @click="openChat">联系对方</van-button>
        </div>

        <p v-if="readonly" class="muted readonly-tip">该订单已结束，只能查看，无法继续操作。</p>
      </div>

      <div v-if="showActionBar" class="action-bar">
        <div class="action-inner">
          <template v-if="isBuyer && order.status === 'PENDING_PAY'">
            <van-button round plain :loading="cancelling" @click="cancel">取消订单</van-button>
            <span class="muted wait-tip">等待卖家确认并支付平台服务费</span>
          </template>
          <template v-else-if="isSeller && order.status === 'PENDING_PAY'">
            <van-button round plain :loading="cancelling" @click="cancel">取消订单</van-button>
            <van-button v-if="order.feeStatus === 'PAYING'" round type="primary" @click="openPayQr">
              继续支付服务费（¥{{ feeAmount }}）
            </van-button>
            <van-button v-else round type="primary" :loading="confirming" @click="confirmOrder">
              确认订单（¥{{ feeAmount }}）
            </van-button>
          </template>
          <template v-else-if="order.status === 'MEET_PENDING'">
            <van-button v-if="isSeller" round plain type="primary" @click="openMeetChange">
              修改地点时间
            </van-button>
            <van-button v-if="isBuyer" round plain :loading="cancelling" @click="cancel">取消订单</van-button>
            <van-button v-if="isBuyer" round type="primary" :loading="confirmingMeet" @click="confirmMeetChange">
              确认地点时间
            </van-button>
            <span v-else class="muted wait-tip">等你确认地点与时间</span>
          </template>
          <template v-else-if="isBuyer && order.status === 'WAIT_VERIFY'">
            <van-button round plain :loading="cancelling" @click="cancel">取消订单</van-button>
            <van-button v-if="!order.buyerSignAt" round plain type="primary" @click="scrollToSign">
              去签到
            </van-button>
            <van-button round type="primary" :loading="codeLoading" @click="loadCode">
              刷新核销码
            </van-button>
          </template>
          <template v-else-if="order.status === 'WAIT_CONFIRM'">
            <van-button
              v-if="!myDone"
              round
              type="primary"
              :loading="finishingOrder"
              @click="confirmComplete"
            >
              确认完成
            </van-button>
            <span v-else class="muted wait-tip">已确认，等对方确认</span>
          </template>
          <template v-else-if="isBuyer && order.status === 'COMPLETED'">
            <van-button v-if="canApplyRefund" round plain type="danger" @click="openRefundPopup">
              申请退款
            </van-button>
            <van-button round type="primary" @click="goReview">评价卖家</van-button>
          </template>
          <template v-else-if="isSeller && order.status === 'WAIT_VERIFY'">
            <van-button round plain :loading="cancelling" @click="cancel">取消订单</van-button>
            <van-button round type="primary" @click="scrollToVerify">去核销</van-button>
          </template>
        </div>
      </div>
    </template>

    <!-- 申请退款 -->
    <van-popup v-model:show="refundPopup" position="bottom" round>
      <div class="popup">
        <div class="between popup-head">
          <strong>申请退款</strong>
          <van-icon name="cross" size="18" @click="refundPopup = false" />
        </div>
        <p class="muted tip-line">完成交易 7 天内可申请；退款金额不能超过订单金额，卖家同意后按约定线下返还钱款（平台不代收）。</p>
        <van-field
          v-model="refundForm.amount"
          type="number"
          inputmode="decimal"
          label="退款金额"
          placeholder="请输入退款金额"
          :maxlength="8"
        >
          <template #extra>
            <span class="muted">订单金额 {{ money(order.amount) }}</span>
          </template>
        </van-field>
        <van-field v-model="refundForm.reason" type="textarea" rows="3" autosize maxlength="200" label="退款原因" placeholder="例如：缺页、品相与描述不符" />
        <div class="refund-photo">
          <DemoUploader v-model="refundForm.photoUrl" label="问题凭证" file-key="refund" />
        </div>
        <van-button block round type="danger" class="submit-btn" :loading="refunding" @click="applyRefund">
          提交退款申请
        </van-button>
      </div>
    </van-popup>

    <!-- 卖家拒绝退款：必须填写拒绝原因，返回给买家 -->
    <van-popup v-model:show="rejectPopup" position="bottom" round>
      <div class="popup">
        <div class="between popup-head">
          <strong>拒绝退款</strong>
          <van-icon name="cross" size="18" @click="rejectPopup = false" />
        </div>
        <p class="muted tip-line">请填写拒绝退款的原因，买家会在退款卡片看到该原因，并可申请平台介入。</p>
        <van-field
          v-model="rejectReason"
          type="textarea"
          rows="3"
          autosize
          maxlength="200"
          show-word-limit
          label="拒绝原因"
          placeholder="例如：书况与描述一致，不符合退款条件"
        />
        <van-button block round type="danger" class="submit-btn" :loading="rejecting" @click="submitReject">
          确认拒绝
        </van-button>
      </div>
    </van-popup>

    <!-- 发起约见 -->
    <van-popup v-model:show="meetPopup" position="bottom" round>
      <div class="popup">
        <div class="between popup-head">
          <strong>发起约见</strong>
          <van-icon name="cross" size="18" @click="meetPopup = false" />
        </div>
        <van-radio-group v-model="meetForm.type" direction="horizontal" class="meet-type">
          <van-radio name="TRADE">交易约见</van-radio>
          <van-radio name="RETURN">退货约见</van-radio>
        </van-radio-group>
        <van-field v-model="meetForm.place" label="地点" maxlength="60" placeholder="例如：图书馆西门" />
        <label class="native-field">
          <span>时间</span>
          <input v-model="meetForm.datetime" type="datetime-local" />
        </label>
        <van-button block round type="primary" class="submit-btn" :loading="creatingMeet" @click="createMeet">
          发起约见
        </van-button>
        <p class="muted tip-line">对方确认后生效；约定时间 30 分钟后可上报爽约。</p>
      </div>
    </van-popup>

    <!-- 卖家修改交易地点与时间（只允许一次） -->
    <van-popup v-model:show="meetChangePopup" position="bottom" round>
      <div class="popup">
        <div class="between popup-head">
          <strong>修改交易地点与时间</strong>
          <van-icon name="cross" size="18" @click="meetChangePopup = false" />
        </div>
        <van-field v-model="meetChangeForm.place" label="地点" maxlength="60" placeholder="例如：图书馆西门" />
        <label class="native-field">
          <span>时间</span>
          <input v-model="meetChangeForm.datetime" type="datetime-local" />
        </label>
        <van-button block round type="primary" class="submit-btn" :loading="changingMeet" @click="changeMeet">
          提交修改
        </van-button>
        <p class="muted tip-line">按平台规则，交易地点和时间只能修改一次，修改后需买家确认。</p>
      </div>
    </van-popup>

    <!-- 平台服务费：PC 展示微信二维码；移动网页 / App 跳转收银台 -->
    <van-popup v-model:show="payQrVisible" position="bottom" round :close-on-click-overlay="false">
      <div class="popup pay-popup">
        <div class="between popup-head">
          <strong>支付平台服务费</strong>
          <van-icon name="cross" size="18" @click="closePayQr" />
        </div>
        <p class="pay-amount">¥{{ payQr.amount }}</p>
        <template v-if="payQr.redirectUrl">
          <p class="muted tip-line center">
            已为你打开{{ payQr.payMode === 'alipay_wap' ? '支付宝' : '微信' }}收银台，若没有自动跳转请点下方按钮
          </p>
          <van-button block round type="primary" class="submit-btn" @click="openPayUrl">打开支付页面</van-button>
          <van-button block round plain class="submit-btn" @click="checkPayNow">我已完成支付</van-button>
        </template>
        <template v-else>
          <div class="qr-wrap">
            <img v-if="payQr.qrImage" :src="`data:image/png;base64,${payQr.qrImage}`" alt="微信支付二维码" />
            <van-loading v-else size="24" />
          </div>
          <p class="muted tip-line center">请用微信「扫一扫」完成支付；支付成功后本页会自动刷新</p>
          <van-button block round type="primary" class="submit-btn" @click="checkPayNow">我已完成支付</van-button>
        </template>
        <p class="muted tip-line center">支付单号 {{ payQr.payNo }}</p>
      </div>
    </van-popup>

    <!-- 移动端支付渠道选择：微信 / 支付宝跳转收银台 -->
    <van-action-sheet
      v-model:show="payChannelSheet"
      :actions="payChannelActions"
      cancel-text="取消"
      description="选择支付方式，确认后将跳转到收银台完成支付"
      @select="onPickPayChannel"
    />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showImagePreview, showToast } from 'vant'
import { conversationApi, listingApi, orderApi, payApi, pickupApi } from '@/api'
import { clientTag, isMobile, isWechatBrowser, jumpToPay, takePendingPay } from '@/utils/client'
import { useUserStore } from '@/store/user'
import {
  MEET_TYPE,
  conditionText,
  meetStatusText,
  mediaUrl,
  money,
  orderStatusText,
  remainText,
  shortDate,
  usableCover
} from '@/utils/format'
import DemoUploader from '@/components/DemoUploader.vue'
import EmptyState from '@/components/EmptyState.vue'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const orderNo = String(route.params.orderNo || '')
const order = ref(null)
const listing = ref(null)
const point = ref(null)
const loading = ref(true)
const loadError = ref('')

const code = ref('')
const countdown = ref(0)
const codeError = ref('')
const codeLoading = ref(false)
let timer = null
let clock = null

const confirming = ref(false)
const confirmingMeet = ref(false)
const changingMeet = ref(false)
const cancelling = ref(false)
const verifying = ref(false)
const collecting = ref(false)
const payGuide = ref(false)
const collectChannel = ref('')
const signing = ref(false)
const finishingOrder = ref(false)
const regenerating = ref(false)
const refunding = ref(false)
const agreeing = ref(false)
const rejecting = ref(false)
const arbitrating = ref(false)
const noShowBusy = ref(false)
const creatingMeet = ref(false)
const confirmingId = ref(null)

const verifyForm = reactive({ code: '', signPhotoUrl: '' })
const signForm = reactive({ photoUrl: '' })
const refundForm = reactive({ reason: '', photoUrl: '', amount: '' })
const meetForm = reactive({ type: 'TRADE', place: '', datetime: '' })
const meetChangeForm = reactive({ place: '', datetime: '' })
const refundPopup = ref(false)
const rejectPopup = ref(false)
const rejectReason = ref('')
const meetPopup = ref(false)
const meetChangePopup = ref(false)

const meets = ref([])
const nowTs = ref(Date.now())
const manualRefundId = ref('')
const refundId = ref('')

const refundCacheKey = `tl_refund_${orderNo}`

const isBuyer = computed(
  () => Boolean(order.value) && Number(order.value.buyerId) === Number(store.userId)
)
const isSeller = computed(
  () => Boolean(order.value) && Number(order.value.sellerId) === Number(store.userId)
)
/** 卖家绑定的线下收款账户（仅买家可见）：两种都填时默认建议微信，买家仍可自行选择 */
const sellerPayAccounts = computed(() => {
  const o = order.value
  if (!o) return []
  const list = []
  if (o.sellerPayWechat) list.push({ type: 'WECHAT', label: '微信', account: o.sellerPayWechat, qr: o.sellerPayWechatQr || '' })
  if (o.sellerPayAlipay) list.push({ type: 'ALIPAY', label: '支付宝', account: o.sellerPayAlipay, qr: o.sellerPayAlipayQr || '' })
  return list
})
const sellerPreferredText = computed(() => {
  const p = order.value?.sellerPayPreferred
  if (p === 'WECHAT') return '微信'
  if (p === 'ALIPAY') return '支付宝'
  return ''
})
/** 打开微信/支付宝 App 的 deep link 只在手机端给（桌面端点了也没反应） */
const onMobileDevice = isMobile()
const sellerPreferredChannel = computed(() => {
  const preferred = order.value?.sellerPayPreferred
  const types = sellerPayAccounts.value.map((a) => a.type)
  if (preferred && types.includes(preferred)) return preferred
  return types[0] || 'WECHAT'
})
/** 双账户默认微信；只有一个账户就默认那个账户 */
const bothChannels = computed(() => sellerPayAccounts.value.length > 1)
const collectStartLabel = computed(() =>
  bothChannels.value ? '微信/支付宝' : sellerPreferredChannel.value === 'ALIPAY' ? '支付宝' : '微信'
)
const collectDone = computed(() =>
  Boolean(order.value?.collectBuyerAt && order.value?.collectSellerAt)
)
const channelLabel = computed(() => (collectChannel.value === 'ALIPAY' ? '支付宝' : '微信'))
const channelTone = computed(() => (collectChannel.value === 'ALIPAY' ? 'info' : 'ok'))
const currentPayAccount = computed(
  () => sellerPayAccounts.value.find((a) => a.type === collectChannel.value)?.account || ''
)
const currentPayQr = computed(
  () => sellerPayAccounts.value.find((a) => a.type === collectChannel.value)?.qr || ''
)
const cover = computed(() => usableCover(listing.value?.coverUrl))
const condition = computed(() => listing.value?.conditionLevel || listing.value?.condition || '')
const showCode = computed(() => isBuyer.value && ['WAIT_VERIFY', 'FROZEN'].includes(order.value?.status))
const myDone = computed(() => Boolean(isBuyer.value ? order.value?.buyerDoneAt : order.value?.sellerDoneAt))
const autoTip = computed(() => {
  const ts = order.value?.autoCompleteAt
  if (!ts) return '24 小时内双方未全部确认，系统将自动完成订单。'
  return `若 ${fmtTime(ts)} 前仍未全部确认，系统将自动完成订单。`
})
const readonly = computed(() => ['REFUNDED', 'CLOSED', 'SETTLED'].includes(order.value?.status))

const needsRefundId = computed(
  () => Boolean(order.value) && ['REFUNDING', 'REFUND_AGREED', 'ARBITRATING'].includes(order.value.status)
)
const showRefundCard = computed(
  () =>
    Boolean(order.value) &&
    (['REFUNDING', 'REFUND_AGREED', 'REFUNDED', 'ARBITRATING'].includes(order.value.status) ||
      Boolean(refundId.value) ||
      Boolean(order.value.refundReason))
)
const refundStatusText = computed(() => {
  const s = order.value?.status
  if (s === 'REFUNDING') return '等待卖家处理'
  if (s === 'REFUND_AGREED') return '卖家已同意，退款处理中'
  if (s === 'REFUNDED') return '退款已完成'
  if (s === 'ARBITRATING') return '平台介入中'
  const rs = latestRefund.value?.status
  if (rs === 'REJECTED') return '卖家已拒绝'
  if (rs === 'REFUNDED') return '退款已完成'
  if (rs === 'PENDING') return '等待卖家处理'
  return '退款处理中'
})
const refundTone = computed(() => {
  const s = order.value?.status
  if (s === 'REFUNDED' || latestRefund.value?.status === 'REJECTED') return 'muted'
  if (s === 'ARBITRATING') return 'danger'
  return 'warn'
})

const completedTs = computed(() => {
  const raw = order.value?.completedAt || order.value?.verifiedAt || order.value?.settledAt
  if (!raw) return 0
  const t = new Date(String(raw).replace(' ', 'T')).getTime()
  return Number.isNaN(t) ? 0 : t
})
const canApplyRefund = computed(() => {
  if (!isBuyer.value || order.value?.status !== 'COMPLETED') return false
  if (!completedTs.value) return false
  return nowTs.value - completedTs.value <= 7 * 24 * 3600 * 1000
})
const refundDeadline = computed(() => (completedTs.value ? completedTs.value + 7 * 24 * 3600 * 1000 : 0))

const mmss = computed(() => {
  const s = Math.max(0, countdown.value)
  return `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`
})

const statusTone = computed(() => {
  const s = order.value?.status
  if (s === 'PENDING_PAY' || s === 'REFUNDING' || s === 'REFUND_AGREED') return 'warn'
  if (s === 'CLOSED' || s === 'REFUNDED') return 'muted'
  if (s === 'COMPLETED' || s === 'SETTLED') return 'done'
  if (s === 'ARBITRATING') return 'danger'
  return 'active'
})

const statusIcon = computed(
  () =>
    ({
      PENDING_PAY: 'clock-o',
      WAIT_VERIFY: 'scan',
      COMPLETED: 'passed',
      REFUNDING: 'refund-o',
      REFUND_AGREED: 'revoke',
      REFUNDED: 'back-top',
      ARBITRATING: 'warning-o',
      CLOSED: 'close',
      FROZEN: 'balance-pay',
      VERIFIED: 'passed',
      SETTLED: 'gold-coin-o'
    })[order.value?.status] || 'info-o'
)

const statusDesc = computed(() => {
  const s = order.value?.status
  const map = {
    PENDING_PAY: order.value?.expireAt
      ? `请在 ${remainText(order.value.expireAt)} 内完成支付，超时自动关闭`
      : '请尽快完成支付，超时订单会自动关闭',
    WAIT_VERIFY: isSeller.value ? '买家已付款，等待你当面核销' : '已付款，请向卖家出示核销码',
    COMPLETED: '交易已完成，感谢使用',
    REFUNDING: '退款申请已提交，等待卖家同意或拒绝',
    REFUND_AGREED: '卖家已同意退款，退款处理中',
    REFUNDED: '订单已退款',
    ARBITRATING: '平台正在介入处理退款纠纷',
    CLOSED:
      {
        TIMEOUT: '超过 5 分钟未支付，订单已自动关闭',
        BUYER_CANCEL: '买家取消了订单，商品已重新上架',
        SELLER_CANCEL: '卖家取消了订单，款项原路退回',
        PAID_CANCEL: '付款后取消，款项原路退回'
      }[order.value?.closeType] || '订单已关闭'
  }
  return map[s] || '订单状态更新中'
})

const canReportNoShow = computed(() => {
  if (!order.value?.meetTime) return false
  if (['COMPLETED', 'CLOSED', 'SETTLED', 'REFUNDED'].includes(order.value.status)) return false
  const t = new Date(String(order.value.meetTime).replace(' ', 'T')).getTime()
  if (Number.isNaN(t)) return false
  return nowTs.value >= t + 30 * 60 * 1000 && (isBuyer.value || isSeller.value)
})

const showActionBar = computed(() => {
  if (!order.value || readonly.value) return false
  const s = order.value.status
  if (s === 'MEET_PENDING') return isBuyer.value || isSeller.value
  if (isBuyer.value) return ['PENDING_PAY', 'WAIT_VERIFY', 'COMPLETED'].includes(s)
  if (isSeller.value) return ['PENDING_PAY', 'WAIT_VERIFY'].includes(s)
  return false
})

/** 卖家确认订单时要付的平台服务费：按需求文档的阶梯口径本地预估，最终以服务端为准。 */
const feeAmount = computed(() => {
  const amount = Number(order.value?.amount || 0)
  if (order.value?.commission != null && Number(order.value.commission) > 0) {
    return Number(order.value.commission).toFixed(2)
  }
  if (amount <= 10) return '1.00'
  if (amount <= 20) return '2.00'
  if (amount <= 30) return '3.00'
  return (Math.round(amount * 0.1 * 100) / 100).toFixed(2)
})

const feeStatusText = computed(() => {
  const s = order.value?.feeStatus
  if (s === 'PAID') return '已支付'
  if (s === 'PAYING') return '待支付'
  if (s === 'REFUNDED') return '已退回'
  if (s === 'FREE') return '会员免服务费'
  return '未支付'
})

const timeline = computed(() => {
  if (!order.value) return []
  return [
    { label: '提交订单', value: order.value.createdAt },
    { label: '卖家确认并支付服务费', value: order.value.paidAt },
    { label: '完成核销', value: order.value.verifiedAt || order.value.completedAt },
    { label: '退款关闭', value: order.value.closedAt }
  ].filter((t) => t.value)
})

function meetTone(status) {
  if (status === 'CONFIRMED') return 'ok'
  if (status === 'CANCELED') return 'muted'
  return 'warn'
}

function fmtTime(input) {
  if (!input) return '待定'
  const raw = String(input).replace('T', ' ')
  return raw.slice(0, 16)
}

function onImgError(e) {
  e.target.style.visibility = 'hidden'
}

function clearTimer() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
}

function startCountdown(seconds) {
  clearTimer()
  countdown.value = Number(seconds) || 0
  if (countdown.value <= 0) return
  timer = setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0) {
      clearTimer()
      // 核销码 15 分钟过期，归零后重新拉取而不是本地循环
      if (showCode.value) loadCode()
    }
  }, 1000)
}

async function loadCode() {
  if (!order.value || codeLoading.value) return
  codeLoading.value = true
  try {
    const res = await orderApi.verifyCode(order.value.orderNo)
    code.value = res?.code || ''
    codeError.value = ''
    if (res?.status && res.status !== order.value.status) order.value.status = res.status
    startCountdown(res?.remainSeconds)
  } catch {
    codeError.value = '核销码获取失败，可稍后重试'
    startCountdown(0)
  } finally {
    codeLoading.value = false
  }
}

async function loadExtras() {
  const tasks = []
  if (order.value?.listingId) tasks.push(listingApi.detail(order.value.listingId))
  else tasks.push(Promise.resolve(null))
  if (order.value?.pointId) tasks.push(pickupApi.get(order.value.pointId))
  else tasks.push(Promise.resolve(null))

  const [listingRes, pointRes] = await Promise.allSettled(tasks)
  if (listingRes.status === 'fulfilled' && listingRes.value) {
    listing.value = listingRes.value.listing || listingRes.value
  }
  if (pointRes.status === 'fulfilled' && pointRes.value) point.value = pointRes.value
}

async function loadMeets() {
  try {
    const res = await orderApi.meets(orderNo)
    meets.value = Array.isArray(res) ? res : res?.records || []
  } catch {
    meets.value = []
  }
}

/** 退款/仲裁申请（后端 /v1/orders/{orderNo}/refunds），用于时间线与退款单号 */
const refunds = ref([])

async function loadRefunds() {
  try {
    const res = await orderApi.refunds(orderNo)
    refunds.value = Array.isArray(res) ? res : res?.records || []
  } catch {
    refunds.value = []
  }
}

const latestRefund = computed(() => refunds.value[0] || null)

const REFUND_STATUS_TEXT = {
  PENDING: '等待卖家处理',
  AGREED: '卖家已同意，退款处理中',
  REJECTED: '卖家已拒绝',
  ARBITRATING: '平台介入中',
  ARBITRATED: '平台已判定',
  REFUNDED: '已退款'
}

const progressSteps = computed(() => {
  const o = order.value
  if (!o) return []
  const steps = []
  steps.push({
    title: '下单',
    time: o.createdAt,
    desc: `订单金额 ${money(o.amount)}`,
    state: 'done'
  })
  const paid = Boolean(o.paidAt) || ['WAIT_VERIFY', 'COMPLETED', 'REFUNDING', 'REFUND_AGREED', 'REFUNDED', 'ARBITRATING'].includes(o.status)
  steps.push({
    title: '支付',
    time: o.paidAt,
    desc: paid ? '货款由平台担保，核销后才结算给卖家' : o.status === 'PENDING_PAY' ? '待支付，超时自动关闭' : '',
    state: paid ? 'done' : o.status === 'PENDING_PAY' ? 'active' : 'todo'
  })
  steps.push({
    title: '约定见面',
    time: o.meetTime,
    desc: o.meetPlace ? `地点：${o.meetPlace}` : '买卖双方在私信里约定时间地点',
    state: o.meetTime ? 'done' : paid ? 'active' : 'todo'
  })
  steps.push({
    title: '当面核销',
    time: o.signAt || o.completedAt,
    desc: o.signPhotoUrl ? '卖家已上传签到照片，交易完成' : '卖家输入 6 位核销码并上传签到照',
    state: o.completedAt || o.signAt ? 'done' : o.status === 'WAIT_VERIFY' ? 'active' : 'todo'
  })

  const latest = refunds.value[0]
  if (latest || ['REFUNDING', 'REFUND_AGREED', 'REFUNDED', 'ARBITRATING'].includes(o.status)) {
    const status = latest?.status || o.status
    steps.push({
      title: '售后退款',
      time: latest?.createdAt,
      desc: [
        REFUND_STATUS_TEXT[status] || status,
        latest?.amount ? `退款金额：${money(latest.amount)}` : '',
        latest?.reason ? `原因：${latest.reason}` : '',
        latest?.rejectReason ? `卖家拒绝原因：${latest.rejectReason}` : ''
      ]
        .filter(Boolean)
        .join(' · '),
      state: ['REFUNDED', 'ARBITRATED', 'REJECTED'].includes(status) ? 'done' : 'active'
    })
    if (latest?.decidedAt || latest?.refundedAt) {
      steps.push({
        title:
          latest.platformVerdict === 'SELLER_FAULT'
            ? '平台判定：卖家责任，强制退款'
            : status === 'REJECTED'
              ? '卖家拒绝退款'
              : '售后处理完成',
        time: latest.refundedAt || latest.decidedAt,
        desc: [latest.platformRemark, latest.rejectReason ? `拒绝原因：${latest.rejectReason}` : '']
          .filter(Boolean)
          .join(' · '),
        state: 'done'
      })
    }
  }
  if (o.status === 'CLOSED') {
    steps.push({ title: '订单关闭', time: o.closedAt, desc: o.closeType || '', state: 'todo' })
  }
  return steps
})

function restoreRefundId() {
  let saved = ''
  try {
    saved = localStorage.getItem(refundCacheKey) || ''
  } catch {
    saved = ''
  }
  refundId.value = String(
    order.value?.refundId || order.value?.refund?.id || refunds.value[0]?.id || saved || ''
  )
  manualRefundId.value = refundId.value
}

async function load() {
  loading.value = true
  loadError.value = ''
  clearTimer()
  try {
    order.value = await orderApi.detail(orderNo)
    collectChannel.value = order.value.collectChannel || sellerPreferredChannel.value
    await loadRefunds()
    restoreRefundId()
    await Promise.all([loadExtras(), loadMeets()])
    if (showCode.value) loadCode()
  } catch {
    order.value = null
    loadError.value = '订单不存在或无权查看'
  } finally {
    loading.value = false
  }
}

function saveRefundId() {
  const id = String(manualRefundId.value || '').trim()
  if (!/^\d+$/.test(id)) return showToast('请输入数字退款单号')
  refundId.value = id
  try {
    localStorage.setItem(refundCacheKey, id)
  } catch {
    // 隐私模式忽略
  }
  showToast('退款单号已保存')
}

async function copyNo() {
  try {
    await navigator.clipboard.writeText(orderNo)
    showToast('订单号已复制')
  } catch {
    showToast('复制失败，请长按选择订单号')
  }
}

function goListing() {
  if (order.value?.listingId) router.push(`/listing/${order.value.listingId}`)
}

function goReview() {
  router.push(`/review/${orderNo}`)
}

function scrollToVerify() {
  document.getElementById('verify-card')?.scrollIntoView({ behavior: 'smooth', block: 'center' })
}

async function openChat() {
  if (!store.isLogin) return router.push({ path: '/login', query: { redirect: route.fullPath } })
  try {
    // 按订单打开会话：买家点了找卖家，卖家点了找买家；不要用 listingId，卖家自己点会撞「不能与自己聊天」
    const c = await conversationApi.createByOrder(order.value.orderNo)
    if (c?.id) {
      await promptOrderCard(c.id)
      router.push({ path: `/chat/${c.id}`, query: { listingId: order.value.listingId } })
    }
  } catch {
    // 请求层已经提示
  }
}

/** 向对方发起聊天前：这条会话里没发过本订单的信息卡，就问一下要不要先发过去。 */
async function promptOrderCard(conversationId) {
  const o = order.value
  if (!o?.id) return
  try {
    const res = await conversationApi.cardSent(conversationId, 'ORDER_CARD', Number(o.id))
    if (res?.sent) return
  } catch {
    return
  }
  try {
    await showConfirmDialog({
      title: '把订单信息发给对方？',
      message: `订单号：${o.orderNo}\n教材：${listing.value?.title || '教材'}\n金额：¥${money(o.amount)}\n状态：${orderStatusText(o.status, o.closeType)}\n\n先发过去，对方才知道你说的是哪一单。`,
      confirmButtonText: '发送订单信息',
      cancelButtonText: '直接聊天'
    })
  } catch {
    return
  }
  try {
    await conversationApi.send(conversationId, {
      type: 'ORDER_CARD',
      content: `【订单】${o.orderNo}\n教材：${listing.value?.title || '教材'}\n金额：¥${money(o.amount)}\n状态：${orderStatusText(o.status, o.closeType)}`,
      extra: String(o.id)
    })
  } catch {
    // 发送失败不挡进入对话
  }
}

async function confirmOrder() {
  if (confirming.value) return
  try {
    await showConfirmDialog({
      title: '确认订单并支付服务费',
      message: `确认后需支付平台服务费 ¥${feeAmount.value}（按卖家成交收益阶梯计费）。付款成功后订单才进入待见面，未支付则买家看不到确认结果。买家未在 10 分钟内等到确认，订单将自动取消。`,
      confirmButtonText: '确认并支付'
    })
  } catch {
    return
  }
  // PC 网页只出微信二维码；移动网页 / App 允许选微信或支付宝跳转收银台
  if (isMobile()) {
    await loadPayMethods()
    const options = payChannelActions.value
    if (options.length > 1) {
      payChannelSheet.value = true
      return
    }
    if (options.length === 1) return doConfirmOrder(options[0].value)
  }
  doConfirmOrder('')
}

async function loadPayMethods() {
  try {
    const m = await payApi.methods()
    payMethods.wechat = !!m?.wechat
    payMethods.alipay = !!m?.alipay
    payMethods.alipayWap = !!m?.alipayWap
    payMethods.mock = !!m?.mock
  } catch {
    payMethods.wechat = false
    payMethods.alipay = false
    payMethods.alipayWap = false
  }
}

function onPickPayChannel(action) {
  payChannelSheet.value = false
  doConfirmOrder(action?.value || '')
}

async function doConfirmOrder(channel) {
  if (confirming.value) return
  confirming.value = true
  try {
    const res = await orderApi.confirm(orderNo, channel || undefined, clientTag())
    if (res?.feeStatus === 'PAYING') {
      await load()
      await openPayQr()
      showToast(isMobile() ? '正在跳转支付，完成后回到本页即可' : '请扫码支付平台服务费')
    } else {
      showToast('已确认，等待与买家确认交易地点和时间')
      await load()
    }
  } catch {
    // 请求层已经提示
  } finally {
    confirming.value = false
  }
}

// --------------------------------------------------------------- 服务费支付（扫码 / 跳转）

const payQrVisible = ref(false)
const payQr = reactive({ qrImage: '', amount: '0.00', payNo: '', payMode: '', redirectUrl: '' })
const payChannelSheet = ref(false)
const payMethods = reactive({ wechat: false, alipay: false, alipayWap: false, mock: false })
const payChannelActions = computed(() => {
  const list = []
  if (payMethods.wechat) list.push({ name: '微信支付', subname: '跳转到微信收银台支付', value: 'WECHAT' })
  if (payMethods.alipay && payMethods.alipayWap) list.push({ name: '支付宝', subname: '跳转到支付宝收银台支付', value: 'ALIPAY' })
  return list
})
let payTimer = null

async function openPayQr() {
  try {
    const data = await orderApi.payQr(orderNo)
    payQr.qrImage = data.qrImage || ''
    payQr.amount = Number(data.amount || 0).toFixed(2)
    payQr.payNo = data.payNo || ''
    payQr.payMode = data.payMode || 'native'
    payQr.redirectUrl = data.redirectUrl || ''
    payQrVisible.value = true
    if (payQr.redirectUrl && isMobile()) {
      if (isWechatBrowser() && payQr.payMode === 'alipay_wap') {
        showToast('微信内打不开支付宝收银台，请点右上角「在浏览器打开」')
      } else {
        jumpToPay(payQr.redirectUrl, { type: 'order', id: orderNo })
      }
    }
    startPayPolling()
  } catch {
    // 请求层已经提示（常见：预支付单已过期，重新确认即可）
  }
}

function openPayUrl() {
  if (!payQr.redirectUrl) return
  jumpToPay(payQr.redirectUrl, { type: 'order', id: orderNo })
}

/** 从微信 / 支付宝付完款回到本页时，补查一次最终状态 */
async function resumePendingPay() {
  const pending = takePendingPay()
  if (!pending || pending.type !== 'order' || pending.id !== orderNo) return
  try {
    const s = await orderApi.payStatus(orderNo)
    if (s.feeStatus === 'PAID') {
      showToast('服务费支付成功，订单已确认')
      await load()
    } else if (s.feeStatus === 'PAYING') {
      showToast('正在确认支付结果，请稍候…')
      startPayPolling()
    }
  } catch {
    // 查询失败时用户可手动点「我已完成支付」
  }
}

function startPayPolling() {
  stopPayPolling()
  payTimer = setInterval(checkPayOnce, 3000)
}

function stopPayPolling() {
  if (payTimer) {
    clearInterval(payTimer)
    payTimer = null
  }
}

async function checkPayOnce() {
  try {
    const s = await orderApi.payStatus(orderNo)
    if (s.feeStatus === 'PAID') {
      stopPayPolling()
      payQrVisible.value = false
      showToast('服务费支付成功，订单已确认')
      await load()
    } else if (s.orderStatus === 'CLOSED' || s.feeStatus === 'REFUNDED') {
      stopPayPolling()
      payQrVisible.value = false
      showToast('订单已关闭，本次未完成支付')
      await load()
    }
  } catch {
    // 轮询失败静默重试，避免弹层里一直弹错误提示
  }
}

async function checkPayNow() {
  await checkPayOnce()
}

function closePayQr() {
  payQrVisible.value = false
  stopPayPolling()
}

function openMeetChange() {
  meetChangeForm.place = order.value?.meetPlace || ''
  meetChangeForm.datetime = toInputTime(order.value?.meetTime)
  meetChangePopup.value = true
}

async function changeMeet() {
  if (changingMeet.value) return
  const place = meetChangeForm.place.trim()
  const time = fromInputTime(meetChangeForm.datetime)
  if (!place) return showToast('请填写交易地点')
  if (!time) return showToast('请选择交易时间')
  try {
    await showConfirmDialog({
      title: '修改交易地点和时间',
      message: '按平台规则，每个订单只能修改一次，修改后需要买家确认。确定提交？',
      confirmButtonText: '提交修改'
    })
  } catch {
    return
  }
  changingMeet.value = true
  try {
    await orderApi.changeMeet(orderNo, { type: 'TRADE', place, time })
    meetChangePopup.value = false
    showToast('已提交，等待买家确认')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    changingMeet.value = false
  }
}

async function confirmMeetChange() {
  if (confirmingMeet.value) return
  try {
    await confirmMeetDialog()
  } catch {
    return
  }
  confirmingMeet.value = true
  try {
    await orderApi.confirmMeetChange(orderNo)
    showToast('已确认，等待当面核销')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    confirmingMeet.value = false
  }
}

function confirmMeetDialog() {
  return showConfirmDialog({
    title: '确认交易地点和时间',
    message: `地点：${order.value?.meetPlace || '未填写'}\n时间：${fmtTime(order.value?.meetTime)}\n确认后进入待核销，卖家当面核销并上传签到照。`,
    confirmButtonText: '确认'
  })
}

async function cancel() {
  if (cancelling.value) return
  const paid = ['MEET_PENDING', 'WAIT_VERIFY'].includes(order.value?.status)
  try {
    await showConfirmDialog({
      title: '取消订单',
      message: paid
        ? '该订单已支付平台服务费。取消后订单关闭、服务费原路退回；若在约定时间后取消或卖家已到场，可能扣除 3 点信誉分。确定取消？'
        : '取消后订单将关闭，确定吗？',
      confirmButtonText: '取消订单'
    })
  } catch {
    return
  }
  cancelling.value = true
  try {
    await orderApi.cancel(orderNo)
    showToast('订单已取消')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    cancelling.value = false
  }
}

async function regenerateCode() {
  if (regenerating.value) return
  try {
    await showConfirmDialog({
      title: '重新生成核销码',
      message: '生成后旧核销码立即作废，请让买家重新出示。确定生成？',
      confirmButtonText: '生成'
    })
  } catch {
    return
  }
  regenerating.value = true
  try {
    const res = await orderApi.regenerateVerifyCode(orderNo)
    showToast(`新核销码 ${res?.code || ''} 已生成，请告知买家`)
  } catch {
    // 请求层已经提示
  } finally {
    regenerating.value = false
  }
}

async function startCollect(channel) {
  if (collecting.value) return
  collecting.value = true
  try {
    await orderApi.collect(orderNo, channel || sellerPreferredChannel.value)
    showToast('已发起收款，等待双方确认货款')
    await load()
  } catch {
    // 请求层已提示
  } finally {
    collecting.value = false
  }
}

async function confirmPaid() {
  if (collecting.value) return
  collecting.value = true
  try {
    await orderApi.confirmCollect(orderNo)
    showToast(isSeller.value ? '已确认收到货款' : '已确认付款')
    await load()
  } catch {
    // 请求层已提示
  } finally {
    collecting.value = false
  }
}

function previewQr(url) {
  showImagePreview({ images: [mediaUrl(url)], closeable: true })
}

/** 保存收款码到相册：跳转 App 失败时用「扫一扫 → 相册」选这张图 */
async function saveQr() {
  const raw = currentPayQr.value
  if (!raw) return showToast('还没有可保存的收款码')
  const url = mediaUrl(raw)
  try {
    const res = await fetch(url, { mode: 'cors' })
    const blob = await res.blob()
    const objectUrl = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = objectUrl
    a.download = `${channelLabel.value}收款码.png`
    document.body.appendChild(a)
    a.click()
    a.remove()
    window.setTimeout(() => URL.revokeObjectURL(objectUrl), 10000)
    payGuide.value = false
    showToast('收款码已保存到相册')
  } catch {
    // 跨域取 blob 失败时退回大图预览，用户可长按保存
    showImagePreview({ images: [url], closeable: true })
  }
}

/**
 * 无支付资质阶段只做「打开 App 扫一扫」：不涉及任何支付接口，跳转失败与资质无关。
 * 各浏览器对自定义 scheme 限制不同，这里按顺序多试几个，全部失败再给出替代方案。
 */
function openPayApp() {
  if (isWechatBrowser()) {
    // 微信内置浏览器禁止跳转外部 App，只能引导用户在浏览器打开或直接长按识别
    payGuide.value = true
    return
  }
  const isAlipay = collectChannel.value === 'ALIPAY'
  const isAndroid = /Android/i.test(navigator.userAgent || '')
  // Android 优先 intent://（可带包名，成功率最高），再退自定义 scheme；
  // iOS 只能自定义 scheme，微信扫码页在部分版本是 scanqrcode、部分版本是 dl/scan，两个都试。
  const urls = isAlipay
    ? (isAndroid
      ? [
        'intent://platformapi/startapp?appId=20000056#Intent;scheme=alipays;package=com.eg.android.AlipayGphone;end',
        'alipays://platformapi/startapp?appId=20000056',
        'alipay://platformapi/startapp?appId=20000056'
      ]
      : ['alipays://platformapi/startapp?appId=20000056', 'alipay://platformapi/startapp?appId=20000056'])
    : (isAndroid
      ? [
        'intent://scanqrcode#Intent;scheme=weixin;package=com.tencent.mm;end',
        'weixin://scanqrcode',
        'weixin://dl/scan'
      ]
      : ['weixin://scanqrcode', 'weixin://dl/scan'])
  let jumped = false
  const markJumped = () => {
    jumped = true
  }
  document.addEventListener('visibilitychange', markJumped)
  window.addEventListener('blur', markJumped)
  let i = 0
  const tryNext = () => {
    if (jumped || document.hidden) return
    if (i >= urls.length) return
    const url = urls[i++]
    try {
      window.location.href = url
    } catch {
      // 部分浏览器会拦截外部 scheme，继续试下一个
    }
    window.setTimeout(tryNext, 700)
  }
  tryNext()
  window.setTimeout(() => {
    document.removeEventListener('visibilitychange', markJumped)
    window.removeEventListener('blur', markJumped)
    if (!jumped && !document.hidden) {
      payGuide.value = true
    }
  }, 2400)
}

async function submitVerify() {
  if (verifying.value) return
  if (!collectDone.value) return showToast('买卖双方确认货款结清后才能核销')
  if (!/^\d{4,6}$/.test(verifyForm.code.trim())) return showToast('请输入买家出示的核销码')
  if (!verifyForm.signPhotoUrl) return showToast('请上传签到照片')
  verifying.value = true
  try {
    await orderApi.verify(orderNo, {
      code: verifyForm.code.trim(),
      signPhotoUrl: verifyForm.signPhotoUrl
    })
    showToast('核销成功，等买卖双方确认后订单完成')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    verifying.value = false
  }
}

function scrollToSign() {
  const el = document.querySelector('#sign-card')
  if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

/** 浏览器定位；拿不到坐标就让用户重试，宁可签到失败也不放过位置校验。 */
function locate() {
  return new Promise((resolve, reject) => {
    if (!navigator.geolocation) return reject(new Error('当前浏览器不支持定位，请用手机浏览器打开'))
    navigator.geolocation.getCurrentPosition(
      (pos) => resolve({ lat: pos.coords.latitude, lng: pos.coords.longitude }),
      () => reject(new Error('定位失败，请允许定位权限后重试')),
      { enableHighAccuracy: true, timeout: 10000, maximumAge: 60000 }
    )
  })
}

async function submitBuyerSign() {
  if (signing.value) return
  if (!signForm.photoUrl) return showToast('请先上传一张现场照片')
  signing.value = true
  try {
    const { lat, lng } = await locate()
    await orderApi.buyerSign(orderNo, { photoUrl: signForm.photoUrl, lat, lng })
    showToast('签到成功')
    signForm.photoUrl = ''
    await load()
  } catch (e) {
    if (e?.message) showToast(e.message)
    // 请求层已经提示业务错误
  } finally {
    signing.value = false
  }
}

async function confirmComplete() {
  if (finishingOrder.value) return
  finishingOrder.value = true
  try {
    await orderApi.confirmComplete(orderNo)
    showToast('已确认完成')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    finishingOrder.value = false
  }
}

function openRefundPopup() {
  refundForm.amount = order.value?.amount != null ? String(order.value.amount) : ''
  refundForm.reason = ''
  refundForm.photoUrl = ''
  refundPopup.value = true
}

async function applyRefund() {
  if (refunding.value) return
  const raw = String(refundForm.amount ?? '').trim()
  if (!raw) return showToast('请填写退款金额')
  const amount = Number(raw)
  if (!Number.isFinite(amount) || amount <= 0) return showToast('退款金额必须大于 0')
  const orderAmount = Number(order.value?.amount || 0)
  if (amount > orderAmount + 1e-9) return showToast('退款金额不能超过商品价格')
  if (!refundForm.reason.trim()) return showToast('请填写退款原因')
  refunding.value = true
  try {
    const res = await orderApi.refund(orderNo, {
      reason: refundForm.reason.trim(),
      photoUrl: refundForm.photoUrl,
      refundType: 'REFUND_ONLY',
      amount: Math.round(amount * 100) / 100
    })
    if (res?.id) {
      refundId.value = String(res.id)
      manualRefundId.value = refundId.value
      try {
        localStorage.setItem(refundCacheKey, refundId.value)
      } catch {
        // 忽略存储失败
      }
    }
    refundPopup.value = false
    showToast('退款申请已提交，等待卖家处理')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    refunding.value = false
  }
}

async function agreeRefund() {
  if (!refundId.value) return showToast('缺少退款单号')
  try {
    await showConfirmDialog({
      title: '同意退款',
      message: '同意后订单将立即退款，请按约定线下返还钱款；确定同意这笔退款吗？',
      confirmButtonText: '同意退款'
    })
  } catch {
    return
  }
  agreeing.value = true
  try {
    await orderApi.agreeRefund(refundId.value)
    showToast('已同意退款')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    agreeing.value = false
  }
}

function openRejectPopup() {
  if (!refundId.value) return showToast('缺少退款单号')
  rejectReason.value = ''
  rejectPopup.value = true
}

async function submitReject() {
  if (rejecting.value) return
  if (!refundId.value) return showToast('缺少退款单号')
  const reason = rejectReason.value.trim()
  if (!reason) return showToast('请填写拒绝退款的原因')
  rejecting.value = true
  try {
    await orderApi.rejectRefund(refundId.value, { reason })
    rejectPopup.value = false
    showToast('已拒绝退款，原因已返回买家')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    rejecting.value = false
  }
}

async function requestArbitration() {
  if (!refundId.value) return showToast('缺少退款单号')
  try {
    await showConfirmDialog({
      title: '申请平台介入',
      message: '平台将查看双方凭证并作出裁决，确定申请吗？',
      confirmButtonText: '申请介入'
    })
  } catch {
    return
  }
  arbitrating.value = true
  try {
    await orderApi.arbitrateRefund(refundId.value, { note: '买家申请平台介入退款纠纷' })
    showToast('已申请平台介入')
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    arbitrating.value = false
  }
}

function openMeetPopup() {
  meetForm.type = ['REFUNDING', 'REFUND_AGREED'].includes(order.value?.status) ? 'RETURN' : 'TRADE'
  meetForm.place = order.value?.meetPlace || listing.value?.dorm || ''
  meetForm.datetime = ''
  meetPopup.value = true
}

/** 后端 LocalDateTime ↔ <input type="datetime-local">（yyyy-MM-ddTHH:mm）。 */
function toInputTime(value) {
  if (!value) return ''
  const s = String(value).replace(' ', 'T')
  return s.length >= 16 ? s.slice(0, 16) : s
}

function fromInputTime(value) {
  if (!value) return ''
  return value.length === 16 ? `${value}:00` : value
}

async function createMeet() {
  if (creatingMeet.value) return
  if (!meetForm.place.trim()) return showToast('请填写约见地点')
  if (!meetForm.datetime) return showToast('请选择约见时间')
  const time = meetForm.datetime.length === 16 ? `${meetForm.datetime}:00` : meetForm.datetime
  creatingMeet.value = true
  try {
    await orderApi.createMeet(orderNo, {
      type: meetForm.type,
      place: meetForm.place.trim(),
      time
    })
    meetPopup.value = false
    showToast('已发起约见，等待对方确认')
    await loadMeets()
  } catch {
    // 请求层已经提示
  } finally {
    creatingMeet.value = false
  }
}

async function confirmMeet(m, agreed) {
  if (confirmingId.value) return
  let note = ''
  if (!agreed) {
    try {
      await showConfirmDialog({
        title: '拒绝约见',
        message: '拒绝后需要重新发起约见，确定拒绝吗？',
        confirmButtonText: '拒绝'
      })
      note = '时间不合适，请重新约'
    } catch {
      return
    }
  }
  confirmingId.value = m.id
  try {
    await orderApi.confirmMeet(m.id, { agreed, note })
    showToast(agreed ? '已同意约见' : '已拒绝约见')
    await Promise.all([loadMeets(), load()])
  } catch {
    // 请求层已经提示
  } finally {
    confirmingId.value = null
  }
}

async function reportNoShow() {
  if (noShowBusy.value) return
  try {
    await showConfirmDialog({
      title: '上报爽约',
      message: '确认对方在约定时间 30 分钟后仍未到场？上报成功后对方将扣 5 信誉分。',
      confirmButtonText: '确认上报'
    })
  } catch {
    return
  }
  noShowBusy.value = true
  try {
    const res = await orderApi.reportNoShow(orderNo, { note: '约定时间 30 分钟后对方未到场' })
    showToast(`已上报，对方信用分 ${res?.creditDelta ?? -5}`)
    await load()
  } catch {
    // 请求层已经提示
  } finally {
    noShowBusy.value = false
  }
}

onMounted(() => {
  load()
  resumePendingPay()
  clock = setInterval(() => {
    nowTs.value = Date.now()
  }, 30000)
})

onBeforeUnmount(() => {
  clearTimer()
  stopPayPolling()
  if (clock) clearInterval(clock)
  clock = null
})
</script>

<style scoped>
.pay-popup { text-align: center; }
.pay-amount { margin: 4px 0 10px; font-size: 28px; font-weight: 700; color: var(--van-primary-color, #1989fa); }
.qr-wrap { display: flex; align-items: center; justify-content: center; min-height: 240px; }
.qr-wrap img { width: 220px; height: 220px; display: block; }
.center { text-align: center; }
.wait-tip { flex:1; text-align:right; font-size:12px; line-height:1.4; }
.order-detail-page {
  background: var(--bg);
  padding-bottom: 96px;
}
.timeline-card {
  margin-top: 12px;
}
.timeline {
  list-style: none;
  margin: 8px 0 0;
  padding: 0 0 0 4px;
}
.tl-item {
  position: relative;
  display: flex;
  gap: 10px;
  padding: 0 0 14px 14px;
  border-left: 2px solid var(--line);
}
.tl-item:last-child {
  border-left-color: transparent;
  padding-bottom: 0;
}
.tl-dot {
  position: absolute;
  left: -6px;
  top: 3px;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #c9d3e0;
}
.tl-item.done .tl-dot {
  background: var(--brand);
}
.tl-item.active .tl-dot {
  background: var(--accent);
  box-shadow: 0 0 0 4px rgba(226, 112, 58, 0.16);
}
.tl-body {
  flex: 1;
  min-width: 0;
}
.tl-body strong {
  font-size: 14px;
}
.tl-item.todo .tl-body strong,
.tl-item.todo .muted {
  color: #a4aebb;
}
.tl-body p {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.5;
}
.loading-wrap {
  padding-top: 14px;
}
.line-lg,
.line,
.line.short {
  height: 16px;
  margin-bottom: 12px;
}
.line-lg {
  height: 60px;
}
.line.short {
  width: 55%;
}
.empty-wrap {
  margin-top: 16px;
  padding: 0;
}
.status-hero {
  margin-top: 12px;
  border-radius: var(--radius);
  padding: 16px;
  display: flex;
  gap: 12px;
  align-items: flex-start;
  background: linear-gradient(135deg, var(--brand), var(--brand-2));
  color: #fff;
}
.status-hero.warn {
  background: linear-gradient(135deg, #e08a2e, #e6a23c);
}
.status-hero.muted {
  background: linear-gradient(135deg, #6b7480, #8b939c);
}
.status-hero.done {
  background: linear-gradient(135deg, var(--brand), #3d8a66);
}
.status-hero.danger {
  background: linear-gradient(135deg, #b54a3a, #d2644f);
}
.status-main h1 {
  margin: 0 0 4px;
  font-size: 20px;
  font-weight: 800;
}
.status-main p {
  margin: 0;
  font-size: 12px;
  line-height: 1.5;
  opacity: 0.92;
}
.code-card {
  margin-top: 12px;
  text-align: center;
  border: 1px dashed var(--brand);
}
.code-label {
  margin: 0;
  color: var(--muted);
  font-size: 12px;
}
.code-value {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 38px;
  font-weight: 800;
  letter-spacing: 10px;
  color: var(--brand);
  padding: 6px 0 2px 10px;
}
.code-timer {
  margin: 2px 0 8px;
  font-size: 12px;
}
.code-timer strong {
  color: var(--accent);
}
.code-error {
  margin: 4px 0 0;
  color: var(--accent);
  font-size: 12px;
}
.code-tip {
  margin: 10px 0 0;
  font-size: 12px;
  line-height: 1.6;
}
.card {
  margin-top: 12px;
}
.card-title {
  margin: 0 0 10px;
  font-size: 15px;
}
.tip-line {
  margin: 4px 0 8px;
  font-size: 12px;
  line-height: 1.6;
}
.submit-btn {
  margin-top: 12px;
}
.tag.info {
  color: var(--brand);
  background: var(--brand-weak);
}
.seller-pay-tip {
  margin: 0 0 10px;
  font-size: 12px;
  line-height: 1.6;
}
.seller-pay-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line, #ececec);
  border-radius: 12px;
}
.seller-pay-row + .seller-pay-row {
  margin-top: 8px;
}
.seller-pay-row.first {
  border-color: var(--brand, #2f6b4f);
  background: var(--brand-weak, #eef5f0);
}
.pay-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 9px;
  color: #fff;
  flex-shrink: 0;
}
.pay-icon.wechat {
  background: #07c160;
}
.pay-icon.alipay {
  background: #1677ff;
}
.pay-main {
  flex: 1;
  min-width: 0;
}
.pay-main p {
  margin: 2px 0 0;
  font-size: 13px;
  color: var(--muted);
  overflow-wrap: anywhere;
}
.pay-tag {
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--brand, #2f6b4f);
  color: #fff;
  font-size: 11px;
}
.collect-amount {
  margin: 4px 0 10px;
  font-size: 14px;
}
.collect-amount strong {
  font-size: 22px;
  color: var(--price, #e4393c);
}
.collect-channel {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.pay-account {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: var(--muted, #666);
  overflow-wrap: anywhere;
}
.channel-switch {
  display: flex;
  gap: 8px;
  margin: 0 0 10px;
}
.channel-switch .van-button {
  flex: 1;
}
.collect-qr {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 10px;
  border: 1px dashed var(--line, #ddd);
  border-radius: 12px;
  cursor: pointer;
}
.collect-qr img {
  width: min(240px, 70vw);
  height: auto;
  border-radius: 8px;
}
.collect-qr p {
  margin: 0;
  font-size: 12px;
}
.collect-qr .muted-sm {
  color: var(--ink-2);
  font-size: 11px;
  line-height: 1.5;
}
.collect-actions {
  margin-top: 4px;
}
.pay-guide {
  padding: 24px 20px calc(20px + env(safe-area-inset-bottom));
}
.pay-guide-title {
  margin: 0 0 6px;
  font-size: 17px;
  font-weight: 600;
  color: var(--ink-1);
}
.pay-guide-sub {
  margin: 0 0 10px;
  font-size: 13px;
  line-height: 1.7;
}
.pay-guide-steps {
  margin: 0 0 12px;
  padding-left: 20px;
  font-size: 13px;
  line-height: 1.9;
  color: var(--ink-1);
}
.pay-guide-actions {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 4px;
}
.sign-wrap {
  max-width: 160px;
  margin-top: 10px;
}
.refund-reason {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--ink-2);
  line-height: 1.5;
}
.refund-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 10px;
}
.refund-id-fix {
  margin-top: 8px;
  padding: 8px 10px;
  background: #fff8e8;
  border-radius: 8px;
}
.refund-id-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.refund-id-row :deep(.van-cell) {
  flex: 1;
  padding: 6px 8px;
  background: #fff;
  border-radius: 8px;
}
.book-card {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  cursor: pointer;
}
.thumb {
  width: 58px;
  height: 76px;
  border-radius: 8px;
  overflow: hidden;
  flex: none;
  display: grid;
  place-items: center;
  background: var(--brand-weak);
  color: var(--brand);
  font-size: 24px;
  font-weight: 700;
}
.thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.book-main {
  flex: 1;
  min-width: 0;
}
.book-main strong {
  font-size: 14px;
  line-height: 1.45;
}
.book-main p {
  margin: 6px 0 0;
  font-size: 12px;
}
.amount {
  font-size: 16px;
  flex: none;
}
.meet-item {
  padding: 10px 0;
  border-bottom: 1px dashed var(--line);
}
.meet-item:last-of-type {
  border-bottom: 0;
}
.meet-item strong {
  font-size: 13px;
}
.meet-line {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--ink-2);
  display: flex;
  align-items: center;
  gap: 4px;
}
.meet-note {
  margin: 4px 0 0;
  font-size: 11px;
}
.meet-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 6px;
}
.no-show {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
  display: flex;
  flex-direction: column;
  gap: 4px;
  align-items: flex-start;
}
.rows {
  display: grid;
  gap: 9px;
}
.row-item {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  font-size: 13px;
  line-height: 1.5;
}
.row-item > span:first-child {
  color: var(--muted);
  flex: none;
}
.val {
  text-align: right;
  word-break: break-all;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.copy {
  color: var(--brand);
  cursor: pointer;
}
.timeline {
  list-style: none;
  margin: 0;
  padding: 0 0 0 4px;
}
.timeline li {
  position: relative;
  display: flex;
  gap: 12px;
  padding: 0 0 16px 14px;
  border-left: 1px solid var(--line);
}
.timeline li:last-child {
  border-left-color: transparent;
  padding-bottom: 0;
}
.dot {
  position: absolute;
  left: -4px;
  top: 5px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--line);
}
.timeline li.latest .dot {
  background: var(--brand);
  box-shadow: 0 0 0 3px var(--brand-weak);
}
.tl-main strong {
  font-size: 13px;
}
.tl-main p {
  margin: 2px 0 0;
  font-size: 12px;
}
.contact-row {
  margin-top: 12px;
  display: flex;
  justify-content: center;
}
.readonly-tip {
  margin: 16px 4px;
  text-align: center;
  font-size: 12px;
}
.action-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  background: #fff;
  border-top: 1px solid var(--line);
  padding: 8px 12px calc(8px + env(safe-area-inset-bottom, 0px));
  z-index: 20;
}
.action-inner {
  max-width: 1120px;
  margin: 0 auto;
  display: flex;
  gap: 10px;
}
.action-inner :deep(.van-button) {
  flex: 1;
}
.popup {
  padding: 16px 14px calc(14px + env(safe-area-inset-bottom, 0px));
}
.popup-head {
  font-size: 16px;
  margin-bottom: 8px;
}
.refund-photo {
  max-width: 160px;
  margin-top: 10px;
}
.meet-type {
  padding: 4px 0 10px;
}
.native-field {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 16px;
  background: #fff;
  border-bottom: 1px solid var(--line);
  font-size: 14px;
}
.native-field span {
  color: var(--ink-2);
}
.native-field input {
  border: 0;
  background: var(--bg);
  border-radius: 6px;
  padding: 6px 8px;
  color: var(--ink);
  font-size: 13px;
  outline: none;
}
</style>
