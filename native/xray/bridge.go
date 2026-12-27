//go:build android

package xraybridge

import (
	"fmt"
	"os"
	"strconv"
	"sync"

	libxray "github.com/xtls/libxray"
	"github.com/xtls/libxray/xray"
)

// Protector keeps Xray's upstream sockets outside the Android VPN.
type Protector interface {
	ProtectFd(fd int) bool
}

var (
	registerProtector sync.Once
	protectorMu       sync.RWMutex
	protector         Protector
)

type dialer struct{}

func (dialer) ProtectFd(fd int) bool {
	protectorMu.RLock()
	defer protectorMu.RUnlock()
	return protector != nil && protector.ProtectFd(fd)
}

func setProtector(value Protector) {
	protectorMu.Lock()
	defer protectorMu.Unlock()
	protector = value
}

// Start hands Xray its own duplicate of Android's TUN file descriptor.
func Start(config string, tunFd int, dns string, controller Protector) error {
	if xray.GetXrayState() {
		return xray.ErrAlreadyRunning
	}
	setProtector(controller)
	registerProtector.Do(func() { libxray.RegisterDialerController(dialer{}) })
	if err := libxray.SetDNS(dialer{}, dns); err != nil {
		setProtector(nil)
		return err
	}
	if err := os.Setenv("XRAY_TUN_FD", strconv.Itoa(tunFd)); err != nil {
		libxray.ResetDNS()
		setProtector(nil)
		return err
	}
	if err := xray.RunXray(config); err != nil {
		_ = Stop()
		return fmt.Errorf("start Xray: %w", err)
	}
	return nil
}

func Stop() error {
	err := xray.StopXray()
	libxray.ResetDNS()
	setProtector(nil)
	_ = os.Unsetenv("XRAY_TUN_FD")
	return err
}
